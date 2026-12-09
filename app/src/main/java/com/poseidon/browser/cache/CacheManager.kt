package com.poseidon.browser.cache

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Gestionnaire du cache : taille réelle, vidage et limite maximale configurable. */
class CacheManager(private val context: Context) {

    suspend fun cacheSizeBytes(): Long = withContext(Dispatchers.IO) { dirSize(context.cacheDir) }

    private fun dirSize(f: File): Long {
        if (!f.exists()) return 0
        if (f.isFile) return f.length()
        return f.listFiles()?.sumOf { dirSize(it) } ?: 0
    }

    /** Vide le cache HTTP des WebView et les fichiers temporaires. À appeler sur le thread principal. */
    suspend fun clearCache(anyWebView: WebView?, keepReader: Boolean = false) {
        withContext(Dispatchers.Main) {
            val wv = anyWebView ?: WebView(context.applicationContext)
            wv.clearCache(true)
            if (anyWebView == null) wv.destroy()
        }
        withContext(Dispatchers.IO) {
            context.cacheDir.listFiles()?.forEach { f ->
                // Le dossier WebView est géré par clearCache ; on supprime le reste.
                if (f.name == "WebView") return@forEach
                // Le lecteur limite lui-même son cache ; on ne le vide pas pendant une lecture.
                if (keepReader && f.name.startsWith("reader")) return@forEach
                f.deleteRecursively()
            }
        }
    }

    /** Vide le cache s'il dépasse la taille maximale choisie. Renvoie vrai si vidé. */
    suspend fun enforceLimit(maxMb: Int, anyWebView: WebView?): Boolean {
        if (maxMb <= 0) return false
        val size = cacheSizeBytes()
        if (size > maxMb * 1024L * 1024L) {
            clearCache(anyWebView, keepReader = true)
            return true
        }
        return false
    }

    fun clearCookiesAndStorage() {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
    }

    companion object {
        fun format(bytes: Long): String = when {
            bytes >= 1024L * 1024 * 1024 -> String.format(java.util.Locale.FRANCE, "%.2f Go", bytes / (1024.0 * 1024 * 1024))
            bytes >= 1024L * 1024 -> String.format(java.util.Locale.FRANCE, "%.1f Mo", bytes / (1024.0 * 1024))
            bytes >= 1024 -> String.format(java.util.Locale.FRANCE, "%.0f Ko", bytes / 1024.0)
            else -> "$bytes o"
        }
    }
}
