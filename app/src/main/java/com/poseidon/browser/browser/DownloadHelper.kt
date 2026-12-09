package com.poseidon.browser.browser

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import com.poseidon.browser.data.DownloadDao
import com.poseidon.browser.data.DownloadEntity

/** Téléchargements via le DownloadManager d'Android (fichiers dans « Téléchargements »). */
class DownloadHelper(private val context: Context, private val dao: DownloadDao) {
    private val dm = context.getSystemService(DownloadManager::class.java)

    data class Info(val id: Long, val status: Int, val downloaded: Long, val total: Long, val localUri: String?, val reason: Int)

    sealed class Outcome {
        data class Started(val fileName: String, val entity: DownloadEntity) : Outcome()
        data class Unsupported(val message: String) : Outcome()
    }

    fun enqueue(url: String, userAgent: String?, contentDisposition: String?, mimeType: String?, isPrivate: Boolean): Outcome {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return Outcome.Unsupported("Ce type de téléchargement (${url.substringBefore(':')}:) n'est pas pris en charge.")
        }
        val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
        val req = DownloadManager.Request(Uri.parse(url)).apply {
            setTitle(fileName)
            setDescription("Poséidon")
            mimeType?.let { setMimeType(it) }
            if (!isPrivate) CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
            userAgent?.let { addRequestHeader("User-Agent", it) }
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
        }
        val id = dm.enqueue(req)
        return Outcome.Started(fileName, DownloadEntity(id, fileName, url, mimeType, System.currentTimeMillis()))
    }

    suspend fun remember(e: DownloadEntity) = dao.insert(e)

    fun query(ids: List<Long>): Map<Long, Info> {
        if (ids.isEmpty()) return emptyMap()
        val result = HashMap<Long, Info>()
        dm.query(DownloadManager.Query().setFilterById(*ids.toLongArray()))?.use { c ->
            val iId = c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
            val iStatus = c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
            val iDone = c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val iTotal = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val iUri = c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI)
            val iReason = c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                result[id] = Info(id, c.getInt(iStatus), c.getLong(iDone), c.getLong(iTotal), c.getString(iUri), c.getInt(iReason))
            }
        }
        return result
    }

    fun uriFor(id: Long): Uri? = dm.getUriForDownloadedFile(id)

    /** Annule / supprime le fichier et retire l'entrée. */
    suspend fun remove(id: Long, deleteFile: Boolean) {
        if (deleteFile) dm.remove(id)
        dao.delete(id)
    }
}
