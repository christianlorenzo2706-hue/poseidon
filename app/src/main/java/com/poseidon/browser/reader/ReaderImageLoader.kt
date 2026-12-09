package com.poseidon.browser.reader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import android.webkit.CookieManager
import androidx.webkit.ProfileStore
import com.poseidon.browser.browser.BrowserController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Dimensions d'une image téléchargée, lues sans décoder les pixels. */
data class ImageInfo(val file: File, val width: Int, val height: Int, val mime: String?)

class ImageLoadException(message: String) : IOException(message)

/**
 * Télécharge les images d'origine (octets inchangés, aucune recompression) dans le cache
 * de l'application. Les requêtes reprennent les cookies de la WebView (profil privé compris),
 * le Referer de la page et l'agent utilisateur : on lit ce que la page affiche déjà, sans
 * contourner les protections du site.
 */
class ReaderImageLoader(private val context: Context) {
    private val permits = Semaphore(3)
    private val normalDir get() = File(context.cacheDir, "reader").apply { mkdirs() }
    private val privateDir get() = File(context.cacheDir, "reader-private").apply { mkdirs() }

    fun dirFor(isPrivate: Boolean): File = if (isPrivate) privateDir else normalDir

    private fun keyOf(url: String): String {
        val md = MessageDigest.getInstance("SHA-1").digest(url.toByteArray())
        return md.joinToString("") { "%02x".format(it) }
    }

    fun cachedFile(url: String, isPrivate: Boolean): File? =
        File(dirFor(isPrivate), keyOf(url)).takeIf { it.isFile && it.length() > 0 }

    suspend fun load(url: String, pageUrl: String, userAgent: String?, isPrivate: Boolean): ImageInfo =
        withContext(Dispatchers.IO) {
            val target = File(dirFor(isPrivate), keyOf(url))
            if (!(target.isFile && target.length() > 0)) {
                permits.withPermit { if (!(target.isFile && target.length() > 0)) download(url, pageUrl, userAgent, isPrivate, target) }
            } else target.setLastModified(System.currentTimeMillis())
            infoOf(target)
        }

    fun infoOf(file: File): ImageInfo {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) {
            file.delete()
            throw ImageLoadException("Le fichier reçu n'est pas une image lisible.")
        }
        return ImageInfo(file, o.outWidth, o.outHeight, o.outMimeType)
    }

    private fun download(url: String, pageUrl: String, userAgent: String?, isPrivate: Boolean, target: File) {
        val tmp = File(target.parentFile, target.name + ".part")
        if (url.startsWith("data:", ignoreCase = true)) {
            val comma = url.indexOf(',')
            if (comma < 0 || !url.substring(0, comma).contains(";base64", true)) throw ImageLoadException("Image intégrée non prise en charge.")
            val bytes = Base64.decode(url.substring(comma + 1), Base64.DEFAULT)
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) throw ImageLoadException("Écriture impossible dans le cache.")
            return
        }
        var current = url
        var redirects = 0
        while (true) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                if (!userAgent.isNullOrBlank()) setRequestProperty("User-Agent", userAgent)
                if (pageUrl.startsWith("http")) setRequestProperty("Referer", pageUrl)
                cookiesFor(current, isPrivate)?.let { setRequestProperty("Cookie", it) }
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location") ?: throw ImageLoadException("Redirection invalide.")
                    current = URL(URL(current), loc).toString()
                    if (++redirects > 5) throw ImageLoadException("Trop de redirections.")
                    continue
                }
                if (code !in 200..299) throw ImageLoadException("Le serveur a refusé l'image (HTTP $code).")
                val type = conn.contentType?.lowercase()
                if (type != null && type.startsWith("text/")) throw ImageLoadException("Le site a renvoyé une page au lieu de l'image (accès protégé).")
                conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it, 64 * 1024) } }
                if (!tmp.renameTo(target)) throw ImageLoadException("Écriture impossible dans le cache.")
                return
            } finally {
                conn.disconnect()
                tmp.delete()
            }
        }
    }

    @SuppressLint("RequiresFeature")
    private fun cookiesFor(url: String, isPrivate: Boolean): String? = try {
        val cm = if (isPrivate) {
            ProfileStore.getInstance().getProfile(BrowserController.PRIVATE_PROFILE)?.cookieManager
        } else CookieManager.getInstance()
        cm?.getCookie(url)
    } catch (_: Throwable) {
        null // profil privé non pris en charge : pas de cookie envoyé
    }

    /** Fichier pour une capture d'écran de la page (PNG sans perte). */
    fun captureFile(isPrivate: Boolean, index: Int): File =
        File(dirFor(isPrivate), "capture-${System.currentTimeMillis()}-$index.png")

    /** Supprime les images des sessions privées. */
    fun clearPrivate() {
        privateDir.listFiles()?.forEach { it.delete() }
    }

    /** Limite la taille du cache du lecteur (fichiers les plus anciens supprimés en premier). */
    fun trim(maxBytes: Long = 150L * 1024 * 1024) {
        val files = normalDir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        var total = 0L
        for (f in files) {
            total += f.length()
            if (total > maxBytes) f.delete()
        }
    }

    private val localDir get() = File(context.cacheDir, "reader-local").apply { mkdirs() }

    /**
     * Copie des images choisies par l'utilisateur (sélecteur système) dans le cache privé, octets inchangés.
     * Le dossier est vidé à chaque nouvelle ouverture. Seuls les fichiers que Android sait décoder sont gardés.
     */
    fun importLocal(uris: List<android.net.Uri>): List<File> {
        localDir.listFiles()?.forEach { it.delete() }
        val out = ArrayList<File>()
        uris.forEachIndexed { i, uri ->
            val f = File(localDir, "local-%04d".format(i))
            try {
                context.contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } } ?: return@forEachIndexed
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.path, o)
                if (o.outWidth > 0 && o.outHeight > 0) out += f else f.delete()
            } catch (_: Exception) {
                f.delete()
            }
        }
        return out
    }

    fun clearAll() {
        normalDir.listFiles()?.forEach { it.delete() }
        localDir.listFiles()?.forEach { it.delete() }
        clearPrivate()
    }
}
