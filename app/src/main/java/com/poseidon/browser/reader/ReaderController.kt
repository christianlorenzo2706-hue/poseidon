package com.poseidon.browser.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.poseidon.browser.adblock.AdBlockManager
import com.poseidon.browser.adblock.DomainUtils
import com.poseidon.browser.browser.BrowserController
import com.poseidon.browser.data.ReaderPositionDao
import com.poseidon.browser.data.ReaderPositionEntity
import com.poseidon.browser.tabs.BrowserTab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import kotlin.coroutines.resume

/** Une page du lecteur : URL d'origine de l'image (ou fichier local pour une capture). */
data class ReaderPage(val url: String, val hintWidth: Int = 0, val hintHeight: Int = 0)

sealed interface PageState {
    data object Loading : PageState
    data class Ready(val info: ImageInfo) : PageState
    data class Failed(val message: String) : PageState
}

enum class ReaderSource { DETECTED, SINGLE, MANUAL, CAPTURE, LOCAL }

class ReaderSession(
    /** Onglet d'origine ; null pour des images locales ouvertes depuis l'appareil. */
    val tab: BrowserTab?,
    val pageUrl: String,
    val title: String,
    val pages: List<ReaderPage>,
    val source: ReaderSource,
    val userAgent: String?,
    val startIndex: Int,
    val startFraction: Float,
    /** Mode webtoon proposé automatiquement (bandes verticales). */
    val webtoonHint: Boolean
) {
    val isPrivate get() = tab?.isPrivate ?: false
    val chapterKey = ReaderMath.chapterKey(pageUrl)
    val states = mutableStateMapOf<Int, PageState>()
    var index by mutableIntStateOf(startIndex)
    var fraction by mutableFloatStateOf(startFraction)
    internal val jobs = HashMap<Int, Job>()
}

/** Proposition de secours quand aucune image de chapitre n'a été détectée. */
data class ReaderFallback(
    val tab: BrowserTab,
    val candidates: List<ImageCandidate>,
    val canvases: Int,
    val blobs: Int,
    val reason: String
)

/**
 * Lecteur plein écran : détection des images de la page, chargement, préchargement limité,
 * mémorisation de la position et solutions de secours (choix manuel, capture de l'affichage).
 */
class ReaderController(
    private val app: Context,
    private val scope: CoroutineScope,
    private val positions: ReaderPositionDao,
    private val browser: BrowserController,
    private val adBlock: AdBlockManager
) {
    val loader = ReaderImageLoader(app)
    private val extractScript: String by lazy { app.assets.open("js/reader_extract.js").bufferedReader().use { it.readText() } }

    var session by mutableStateOf<ReaderSession?>(null)
        private set
    var fallback by mutableStateOf<ReaderFallback?>(null)
    /** Opération en cours (détection, capture) affichée à l'utilisateur. */
    var busy by mutableStateOf<String?>(null)
        private set
    private var busyJob: Job? = null
    private var saveJob: Job? = null

    // ---------------- Ouverture ----------------

    /**
     * Mode lecture de la page courante, ou image appuyée longuement ([startUrl]) :
     * les images du chapitre sont détectées dans le DOM ; si l'image appuyée n'en fait
     * pas partie, elle est ouverte seule.
     */
    fun openFromPage(tab: BrowserTab, startUrl: String? = null) {
        val wv = tab.webView ?: run { browser.message("Aucune page chargée."); return }
        val pageUrl = tab.url
        busyJob?.cancel()
        busy = "Recherche des images…"
        busyJob = scope.launch {
            val raw = evaluate(wv, extractScript)
            busy = null
            val parsed = parse(raw)
            if (parsed == null) {
                if (startUrl != null) openSingle(tab, startUrl, wv)
                else fallback = ReaderFallback(tab, emptyList(), 0, 0, "La page n'a pas pu être analysée.")
                return@launch
            }
            val (all, canvases, blobs) = parsed
            val chapter = ImageDetection.chapterImages(all) { url -> adBlock.engine.isKnownAdHost(DomainUtils.hostOf(url)) }
            if (startUrl != null) {
                val i = ImageDetection.indexOf(chapter, startUrl)
                if (i >= 0 && chapter.size > 1) start(tab, pageUrl, chapter, ReaderSource.DETECTED, wv, forcedIndex = i)
                else openSingle(tab, startUrl, wv)
                return@launch
            }
            if (chapter.isNotEmpty()) {
                start(tab, pageUrl, chapter, ReaderSource.DETECTED, wv)
            } else {
                val reason = buildString {
                    append("Aucune image de chapitre détectée sur cette page.")
                    if (canvases > 0) append(" La page dessine $canvases élément(s) <canvas> : leurs images ne sont pas extractibles.")
                    if (blobs > 0) append(" $blobs image(s) sont des données internes (blob:) non extractibles.")
                }
                fallback = ReaderFallback(tab, ImageDetection.clean(all).take(300), canvases, blobs, reason)
            }
        }
    }

    private fun openSingle(tab: BrowserTab, url: String, wv: WebView) {
        if (!ImageDetection.isSupportedUrl(url) && !url.startsWith("data:image/", true)) {
            browser.message("Cette image ne peut pas être ouverte dans le lecteur.")
            return
        }
        start(tab, tab.url, listOf(ImageCandidate(url)), ReaderSource.SINGLE, wv)
    }

    fun openManual(f: ReaderFallback, selected: List<ImageCandidate>) {
        fallback = null
        if (selected.isEmpty()) return
        start(f.tab, f.tab.url, selected, ReaderSource.MANUAL, f.tab.webView)
    }

    private fun start(tab: BrowserTab, pageUrl: String, images: List<ImageCandidate>, source: ReaderSource, wv: WebView?, forcedIndex: Int? = null) {
        val ua = wv?.settings?.userAgentString
        scope.launch {
            val key = ReaderMath.chapterKey(pageUrl)
            val saved = if (forcedIndex == null && !tab.isPrivate && browser.settings.readerRememberPosition && source == ReaderSource.DETECTED)
                withContext(Dispatchers.IO) { positions.get(key) } else null
            val idx = forcedIndex ?: ReaderMath.restoreIndex(saved?.imageIndex, saved?.total, images.size)
            val s = ReaderSession(
                tab = tab, pageUrl = pageUrl, title = tab.title.ifBlank { pageUrl }, source = source,
                pages = images.map { ReaderPage(it.url, it.width, it.height) }, userAgent = ua,
                startIndex = idx, startFraction = if (forcedIndex == null) saved?.fraction ?: 0f else 0f,
                webtoonHint = ImageDetection.looksLikeWebtoon(images)
            )
            session?.let { closeInternal(it) }
            session = s
            if (saved != null && idx > 0) browser.message("Reprise à l'image ${idx + 1} / ${images.size}")
        }
    }

    // ---------------- Images locales (sélecteur système) ----------------

    /**
     * Ouvre des images de l'appareil (sélecteur de fichiers ou dossier choisi par l'utilisateur via le
     * sélecteur système : aucune permission de stockage). Les fichiers sont copiés dans le cache privé
     * du lecteur pour être lus et analysés comme les autres pages.
     */
    fun openLocal(uris: List<android.net.Uri>, title: String) {
        if (uris.isEmpty()) return
        busyJob?.cancel()
        busyJob = scope.launch {
            busy = "Ouverture des images…"
            try {
                val files = withContext(Dispatchers.IO) { loader.importLocal(uris) }
                if (files.isEmpty()) { browser.message("Aucune image lisible."); return@launch }
                val images = files.map { ImageCandidate("file://" + it.path) }
                val s = ReaderSession(
                    tab = null, pageUrl = "local:" + title, title = title, source = ReaderSource.LOCAL,
                    pages = images.map { ReaderPage(it.url) }, userAgent = null, startIndex = 0, startFraction = 0f,
                    webtoonHint = false
                )
                session?.let { closeInternal(it) }
                session = s
                if (files.size < uris.size) browser.message("${uris.size - files.size} fichier(s) ignoré(s) : format non reconnu.")
            } catch (e: Exception) {
                browser.message("Ouverture impossible : ${e.message ?: e.javaClass.simpleName}")
            } finally {
                busy = null
            }
        }
    }

    /** Images d'un dossier choisi (arborescence SAF), triées par nom avec ordre naturel des nombres. */
    fun openLocalFolder(tree: android.net.Uri) {
        scope.launch {
            val (name, uris) = withContext(Dispatchers.IO) {
                val dir = androidx.documentfile.provider.DocumentFile.fromTreeUri(app, tree)
                val list = dir?.listFiles()?.filter { f -> f.isFile && (f.type?.startsWith("image/") == true || ReaderMath.looksLikeImageName(f.name ?: "")) }
                    ?.sortedWith { a, b -> ReaderMath.naturalCompare(a.name ?: "", b.name ?: "") }?.map { it.uri } ?: emptyList()
                (dir?.name ?: "Dossier") to list
            }
            if (uris.isEmpty()) browser.message("Aucune image dans ce dossier.") else openLocal(uris, name)
        }
    }

    // ---------------- Captures (secours autorisé : contenu déjà affiché) ----------------

    /** Capture la zone affichée de la page ([scrolling] = toute la page, écran par écran). */
    fun capture(tab: BrowserTab, scrolling: Boolean) {
        fallback = null
        val wv = tab.webView ?: return
        busyJob?.cancel()
        busyJob = scope.launch {
            val files = ArrayList<File>()
            val startY = wv.scrollY
            try {
                val w = wv.width
                val h = wv.height
                if (w <= 0 || h <= 0) { browser.message("Capture impossible : la page n'est pas affichée."); return@launch }
                val max = if (scrolling) 40 else 1
                for (i in 0 until max) {
                    busy = if (scrolling) "Capture de la page… (${i + 1})" else "Capture…"
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    try {
                        val c = Canvas(bmp)
                        c.drawColor(Color.WHITE)
                        c.translate(-wv.scrollX.toFloat(), -wv.scrollY.toFloat())
                        wv.draw(c)
                        val f = loader.captureFile(tab.isPrivate, i)
                        withContext(Dispatchers.IO) { f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                        files += f
                    } finally {
                        bmp.recycle()
                    }
                    if (!scrolling) break
                    val contentPx = (wv.contentHeight * wv.resources.displayMetrics.density).toInt()
                    if (wv.scrollY + h >= contentPx - 2) break
                    val before = wv.scrollY
                    wv.scrollBy(0, h)
                    delay(700) // laisser la page charger les images paresseuses
                    if (wv.scrollY == before) break
                }
            } finally {
                busy = null
                if (scrolling) wv.scrollTo(wv.scrollX, startY)
            }
            if (files.isEmpty()) return@launch
            start(tab, tab.url, files.map { ImageCandidate("file://" + it.path) }, ReaderSource.CAPTURE, wv)
            browser.message(if (files.size == 1) "Capture de l'affichage ouverte dans le lecteur" else "${files.size} captures ouvertes dans le lecteur")
        }
    }

    fun cancelBusy() {
        busyJob?.cancel()
        busy = null
    }

    // ---------------- Chargement ----------------

    /** Charge la page [i] et précharge les suivantes (nombre limité). */
    fun ensureAround(s: ReaderSession, i: Int) {
        val preload = browser.settings.readerPreload.coerceIn(0, 5)
        for (j in ReaderMath.preloadOrder(i, s.pages.size, preload)) load(s, j)
    }

    fun load(s: ReaderSession, i: Int, retry: Boolean = false) {
        if (i !in s.pages.indices) return
        val st = s.states[i]
        if (!retry && (st is PageState.Ready || s.jobs[i]?.isActive == true)) return
        if (!retry && st is PageState.Failed) return
        s.states[i] = PageState.Loading
        s.jobs[i] = scope.launch {
            val page = s.pages[i]
            val result = runCatching {
                if (page.url.startsWith("file://")) withContext(Dispatchers.IO) { loader.infoOf(File(page.url.removePrefix("file://"))) }
                else loader.load(page.url, s.pageUrl, s.userAgent, s.isPrivate)
            }
            if (session !== s) return@launch
            s.states[i] = result.fold(
                { PageState.Ready(it) },
                { e ->
                    PageState.Failed(
                        when {
                            !browser.online -> "Pas de connexion. L'image sera rechargée au retour du réseau."
                            e is ImageLoadException -> e.message ?: "Erreur"
                            e is java.net.SocketTimeoutException -> "Délai dépassé lors du chargement de l'image."
                            e is java.io.IOException -> "Erreur réseau : ${e.message ?: e.javaClass.simpleName}"
                            else -> "Image illisible : ${e.message ?: e.javaClass.simpleName}"
                        }
                    )
                }
            )
        }
    }

    /** Retour du réseau : recharge les images en échec. */
    fun onOnline() {
        val s = session ?: return
        s.states.filterValues { it is PageState.Failed }.keys.forEach { load(s, it, retry = true) }
    }

    // ---------------- Position ----------------

    fun onPosition(s: ReaderSession, index: Int, fraction: Float) {
        s.index = index
        s.fraction = fraction
        ensureAround(s, index)
        if (s.isPrivate || !browser.settings.readerRememberPosition || s.source != ReaderSource.DETECTED) return
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(800)
            savePosition(s)
        }
    }

    private suspend fun savePosition(s: ReaderSession) {
        if (s.isPrivate || !browser.settings.readerRememberPosition || s.source != ReaderSource.DETECTED) return
        withContext(Dispatchers.IO) {
            positions.upsert(ReaderPositionEntity(s.chapterKey, s.index, s.fraction, s.pages.size, System.currentTimeMillis()))
            positions.trim()
        }
    }

    // ---------------- Fermeture ----------------

    fun close() {
        val s = session ?: return
        session = null
        closeInternal(s)
    }

    private fun closeInternal(s: ReaderSession) {
        s.jobs.values.forEach { it.cancel() }
        s.jobs.clear()
        saveJob?.cancel()
        scope.launch {
            savePosition(s)
            withContext(Dispatchers.IO) {
                if (s.isPrivate) loader.clearPrivate()
                loader.trim()
            }
        }
    }

    /** Ferme le lecteur et fait défiler la page web jusqu'à l'image en cours. */
    fun showInPage() {
        val s = session ?: return
        val url = s.pages.getOrNull(s.index)?.url
        close()
        if (url == null || url.startsWith("file://")) return
        val wv = s.tab?.webView ?: return
        val q = JSONObject.quote(url)
        wv.evaluateJavascript(
            "(function(u){var a=document.querySelectorAll('img');for(var i=0;i<a.length;i++){var e=a[i];" +
                "var s=[e.currentSrc,e.src,e.getAttribute('data-src'),e.getAttribute('data-lazy-src'),e.getAttribute('data-original')];" +
                "for(var k=0;k<s.length;k++){if(s[k]){try{if(new URL(s[k],document.baseURI).href===u){e.scrollIntoView({block:'start'});return true;}}catch(x){}}}}return false;})($q)",
            null
        )
    }

    // ---------------- Outils ----------------

    private suspend fun evaluate(wv: WebView, script: String): String? = suspendCancellableCoroutine { cont ->
        try {
            wv.evaluateJavascript(script) { r -> if (cont.isActive) cont.resume(r) }
        } catch (e: Exception) {
            if (cont.isActive) cont.resume(null)
        }
    }

    private fun parse(raw: String?): Triple<List<ImageCandidate>, Int, Int>? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return try {
            val text = JSONTokener(raw).nextValue() as? String ?: return null
            val o = JSONObject(text)
            val arr = o.getJSONArray("images")
            val list = (0 until arr.length()).map { i ->
                val j = arr.getJSONObject(i)
                ImageCandidate(
                    url = j.optString("url"), naturalWidth = j.optInt("nw"), naturalHeight = j.optInt("nh"),
                    renderedWidth = j.optInt("rw"), renderedHeight = j.optInt("rh"), inReader = j.optBoolean("inReader"),
                    adHint = j.optBoolean("adHint"), lazy = j.optBoolean("lazy"), groupKey = j.optString("group"), alt = j.optString("alt")
                )
            }
            Triple(list, o.optInt("canvases"), o.optInt("blobs"))
        } catch (_: Exception) {
            null
        }
    }
}
