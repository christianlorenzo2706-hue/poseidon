package com.poseidon.browser.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Clés d'API personnelles (DeepL, service compatible OpenAI) : chiffrées en AES-256-GCM avec une clé
 * non exportable de l'Android Keystore, puis écrites dans des préférences privées. Jamais en clair sur
 * le disque, jamais dans les journaux, jamais incluses dans une sauvegarde (allowBackup=false).
 */
class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences("poseidon_secrets", Context.MODE_PRIVATE)

    fun has(name: String) = prefs.contains("blob_$name")

    fun put(name: String, value: String) {
        if (value.isBlank()) { remove(name); return }
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, key())
        val enc = c.doFinal(value.trim().toByteArray(Charsets.UTF_8))
        prefs.edit().putString("iv_$name", b64(c.iv)).putString("blob_$name", b64(enc)).apply()
    }

    fun get(name: String): String? {
        val iv = prefs.getString("iv_$name", null) ?: return null
        val blob = prefs.getString("blob_$name", null) ?: return null
        return try {
            val c = Cipher.getInstance(TRANSFORM)
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            String(c.doFinal(Base64.decode(blob, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun remove(name: String) { prefs.edit().remove("iv_$name").remove("blob_$name").apply() }

    /** Affichage masqué : « ••••abcd ». */
    fun masked(name: String): String? = get(name)?.let { if (it.length <= 4) "••••" else "••••" + it.takeLast(4) }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)

    companion object {
        private const val ALIAS = "poseidon_hermes_secrets"
        private const val TRANSFORM = "AES/GCM/NoPadding"
        const val DEEPL = "deepl_key"
        const val OPENAI = "openai_key"
    }
}
