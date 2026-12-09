package com.poseidon.browser.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

/**
 * Stockage du code PIN / mot de passe : jamais en clair.
 *  1. dérivation PBKDF2-HMAC-SHA256 (120 000 itérations, sel aléatoire de 16 octets) ;
 *  2. l'empreinte obtenue est chiffrée en AES-256-GCM avec une clé non exportable
 *     générée dans l'Android Keystore avant d'être écrite dans les préférences privées.
 */
class CredentialStore(context: Context) {
    private val prefs = context.getSharedPreferences("poseidon_lock", Context.MODE_PRIVATE)

    fun hasCredential(): Boolean = prefs.contains(KEY_BLOB)

    fun save(secret: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(secret, salt, ITERATIONS)
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val enc = cipher.doFinal(hash)
        prefs.edit()
            .putString(KEY_SALT, b64(salt))
            .putString(KEY_IV, b64(cipher.iv))
            .putString(KEY_BLOB, b64(enc))
            .putInt(KEY_ITER, ITERATIONS)
            .putInt(KEY_FAILS, 0)
            .apply()
    }

    fun verify(secret: String): Boolean {
        val salt = prefs.getString(KEY_SALT, null)?.let(::unb64) ?: return false
        val iv = prefs.getString(KEY_IV, null)?.let(::unb64) ?: return false
        val blob = prefs.getString(KEY_BLOB, null)?.let(::unb64) ?: return false
        val iter = prefs.getInt(KEY_ITER, ITERATIONS)
        return try {
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            val stored = cipher.doFinal(blob)
            val ok = MessageDigest.isEqual(stored, derive(secret, salt, iter))
            prefs.edit().putInt(KEY_FAILS, if (ok) 0 else failedAttempts() + 1)
                .putLong(KEY_LAST_FAIL, if (ok) 0 else System.currentTimeMillis()).apply()
            ok
        } catch (e: Exception) {
            false
        }
    }

    fun failedAttempts(): Int = prefs.getInt(KEY_FAILS, 0)
    fun lastFailureAt(): Long = prefs.getLong(KEY_LAST_FAIL, 0)

    fun clear() {
        prefs.edit().clear().apply()
        runCatching { KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(ALIAS) }
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "poseidon_lock_key"
        private const val TRANSFORM = "AES/GCM/NoPadding"
        private const val ITERATIONS = 120_000
        private const val KEY_SALT = "salt"
        private const val KEY_IV = "iv"
        private const val KEY_BLOB = "blob"
        private const val KEY_ITER = "iter"
        private const val KEY_FAILS = "fails"
        private const val KEY_LAST_FAIL = "last_fail"

        fun derive(secret: String, salt: ByteArray, iterations: Int): ByteArray {
            val spec = PBEKeySpec(secret.toCharArray(), salt, iterations, 256)
            return try {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        }

        private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
        private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)
    }
}
