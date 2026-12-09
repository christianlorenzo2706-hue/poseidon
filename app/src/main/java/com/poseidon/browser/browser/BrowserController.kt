package com.poseidon.browser.browser

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.ProfileStore
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.poseidon.browser.adblock.AdBlockManager
import com.poseidon.browser.adblock.BlockModule
import com.poseidon.browser.adblock.DomainUtils
import com.poseidon.browser.ariane.ArianeDetector
import com.poseidon.browser.ariane.ArianeManager
import com.poseidon.browser.ariane.ArianeResolver
import com.poseidon.browser.cache.CacheManager
import com.poseidon.browser.data.AppDatabase
import com.poseidon.browser.data.AppSettings
import com.poseidon.browser.data.BookmarkEntity
import com.poseidon.browser.data.HistoryEntity
import com.poseidon.browser.data.SettingsRepository
import com.poseidon.browser.security.LockManager
import com.poseidon.browser.tabs.BrowserTab
import com.poseidon.browser.tabs.TabManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class UiMessage(val text: String, val actionLabel: String? = null, val action: (() -> Unit)? = null)

/** Appui long sur une image et/ou un lien de la page. */
data class LongPressTarget(val tab: BrowserTab, val imageUrl: String?, val linkUrl: String?)

/**
 * Moteur de navigation : relie les WebView, les onglets, le blocage, Ariane,
 * l'historique, les favoris et les téléchargements. État observable par Compose.
 */
class BrowserController(
    private val app: Context,
    val scope: CoroutineScope,
    val db: AppDatabase,
    val settingsRepo: SettingsRepository,
    val adBlock: AdBlockManager,
    val ariane: ArianeManager,
    val tabs: TabManager,
    val downloads: DownloadHelper,
    val cache: CacheManager,
    val lock: LockManager
) {
    var settings by mutableStateOf(AppSettings())
        private set
    var ready by mutableStateOf(false)
        private set
    var fullscreen by mutableStateOf(false)
    var customView by mutableStateOf<View?>(null)
        private set
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    var online by mutableStateOf(true)
        private set
    var longPress by mutableStateOf<LongPressTarget?>(null)
    /** Appelé au retour du réseau (le lecteur recharge les images en échec). */
    var onOnline: (() -> Unit)? = null

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 16)
    val messages: SharedFlow<UiMessage> = _messages

    /** Isolation réelle des onglets privés (profil WebView séparé) si la WebView du téléphone la prend en charge. */
    val privateIsolation: Boolean by lazy { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }
    private val docStartSupported by lazy { WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) }
    private val messageListenerSupported by lazy { WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) }
    private val pageScript: String by lazy { app.assets.open("js/poseidon.js").bufferedReader().use { it.readText() } }
    private val desktopScript: String by lazy { asset("js/desktop.js") }
    private val diagnosticScript: String by lazy { asset("js/diagnostic.js") }
    private val watchScript: String by lazy { asset("js/diag_watch.js") }
    private val fitScript: String by lazy { asset("js/fit.js") }
    private fun asset(name: String) = app.assets.open(name).bufferedReader().use { it.readText() }
    /** Agent utilisateur par défaut de la WebView du téléphone (sert à connaître la version de Chrome). */
    private val webViewDefaultUa: String by lazy { WebSettings.getDefaultUserAgent(app) }
    private val main = Handler(Looper.getMainLooper())

    /** Taille réelle de la zone web, mesurée par l'hôte Compose (0 tant qu'inconnue). */
    var viewportW = 0
    var viewportH = 0

    // Rappels fournis par l'activité
    var fileChooser: ((ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean)? = null
    var requestStoragePermission: (() -> Unit)? = null

    fun message(text: String, actionLabel: String? = null, action: (() -> Unit)? = null) {
        _messages.tryEmit(UiMessage(text, actionLabel, action))
    }

    // ---------------- Démarrage ----------------

    fun start() {
        scope.launch {
            cleanupPrivateProfile()
            val s = settingsRepo.settings.first()
            applySettings(s)
            if (s.restoreSession) tabs.restoreSession() else db.tabSession().clear()
            if (tabs.tabs.isEmpty()) tabs.newTab(s.homePage, isPrivate = false)
            ready = true
            settingsRepo.settings.collect { applySettings(it) }
        }
        tabs.onSessionChanged = { scheduleSessionSave() }
        tabs.beforeLoad = { tab, wv, url -> syncDesktop(tab, wv, url) }
        tabs.onLastPrivateClosed = { main.postDelayed({ cleanupPrivateProfile() }, 500) }
        ariane.start { tabs.current?.let { ariane.refresh(it) } }
        registerNetwork()
        scope.launch {
            val s = settingsRepo.settings.first()
            if (s.autoUpdateFilters && System.currentTimeMillis() - s.filterLastUpdate > AdBlockManager.UPDATE_INTERVAL_MS) {
                delay(15_000) // laisser la première page se charger
                adBlock.updateLists()
            }
        }
        // Mise en veille des onglets inactifs depuis plus de 10 minutes.
        scope.launch {
            while (true) {
                delay(60_000)
                tabs.suspendInactiveFor(10 * 60_000L)
            }
        }
    }

    private fun applySettings(s: AppSettings) {
        settings = s
        lock.onSettings(s)
        adBlock.onSettings(s)
        if (tabs.maxLiveTabs != s.maxLiveTabs) {
            tabs.maxLiveTabs = s.maxLiveTabs
            tabs.trimLiveTabs()
        }
    }

    @SuppressLint("RequiresFeature")
    private fun cleanupPrivateProfile() {
        if (!privateIsolation || tabs.tabs.any { it.isPrivate }) return
        try {
            ProfileStore.getInstance().deleteProfile(PRIVATE_PROFILE)
        } catch (_: Exception) {
            // Profil inexistant ou encore utilisé : il sera supprimé au prochain démarrage.
        }
    }

    private fun registerNetwork() {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
        online = cm.activeNetwork != null
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                main.post {
                    val wasOffline = !online
                    online = true
                    if (wasOffline) onOnline?.invoke()
                    if (wasOffline) tabs.tabs.filter { it.error != null }.forEach { t ->
                        t.error = null
                        t.webView?.reload()
                    }
                }
            }

            override fun onLost(network: Network) {
                main.post { online = cm.activeNetwork != null }
            }
        })
    }

    private var saveJob: Job? = null
    fun scheduleSessionSave() {
        if (!settings.restoreSession) return
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(1500)
            saveSessionNow()
        }
    }

    suspend fun saveSessionNow() {
        if (!settings.restoreSession) {
            db.tabSession().clear(); return
        }
        val snapshot = tabs.snapshotForSave()
        db.tabSession().replace(snapshot)
    }

    // ---------------- WebView ----------------

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility", "RequiresFeature")
    fun createWebView(context: Context, tab: BrowserTab): WebView {
        val wv = WebView(context)
        if (tab.isPrivate && privateIsolation) {
            ProfileStore.getInstance().getOrCreateProfile(PRIVATE_PROFILE)
            WebViewCompat.setProfile(wv, PRIVATE_PROFILE)
        }
        tab.desktop = wantsDesktop(tab, DomainUtils.hostOf(tab.url))
        configure(wv, tab.isPrivate)
        applyViewSettings(tab, wv)
        tab.scriptHandlers.clear()
        tab.bridgeInstalled = false
        wv.webViewClient = PoseidonWebViewClient(this, tab)
        wv.webChromeClient = PoseidonChromeClient(this, tab)
        wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            onDownload(url, userAgent, contentDisposition, mimeType, tab.isPrivate)
        }
        syncScripts(tab, wv)
        wv.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) tab.logNative("WebView ${r - l}x${b - t} px (avant ${or - ol}x${ob - ot})")
        }
        wv.setOnLongClickListener { handleLongPress(wv, tab) }
        wv.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_UP) tab.lastUserGestureAt = System.currentTimeMillis()
            false
        }
        prelayout(wv, context)
        return wv
    }

    /**
     * Donne à la WebView sa vraie taille AVANT le premier chargement. Une WebView créée hors écran
     * (largeur 0) puis chargée calcule sa fenêtre de mise en page et son zoom initial avec une largeur
     * fausse : la page apparaît minuscule dans un coin (le résultat dépend de la course entre le
     * chargement réseau et l'attache à l'écran). Une fois attachée, la vraie taille est appliquée.
     */
    private fun prelayout(wv: WebView, context: Context) {
        val dm = context.resources.displayMetrics
        val w = if (viewportW > 0) viewportW else dm.widthPixels
        val h = if (viewportH > 0) viewportH else (dm.heightPixels * 0.8f).toInt()
        wv.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        wv.layout(0, 0, w, h)
    }

    // ---------------- Version pour ordinateur ----------------

    private fun wantsDesktop(tab: BrowserTab, host: String?): Boolean {
        if (tab.desktopOverride != null && tab.desktopOverrideHost == host) return tab.desktopOverride!!
        val s = settings
        return DesktopPolicy.resolve(host, s.desktopDefault, s.desktopHosts, s.mobileHosts)
    }

    /**
     * Agent utilisateur et viewport de l'onglet. Mode mobile : comme Chrome Android (viewport du site
     * respecté, 980 px réduits à l'écran sans balise viewport). Mode ordinateur : UA ordinateur, et
     * desktop.js (installé seulement dans ce mode) impose 1280 px. Les bascules d'isolation du mode
     * développeur peuvent remplacer ces valeurs pour l'onglet.
     */
    private fun applyViewSettings(tab: BrowserTab, wv: WebView) {
        val iso = tab.isolation
        wv.settings.userAgentString = if (iso.nativeUa) webViewDefaultUa else UserAgents.forMode(tab.desktop, webViewDefaultUa)
        wv.settings.useWideViewPort = iso.wideViewPort
        wv.settings.loadWithOverviewMode = iso.overviewMode
    }

    /**
     * Installe ou retire les scripts de début de document selon l'état de l'onglet : script de page
     * (si non isolé), desktop.js UNIQUEMENT en version pour ordinateur, journal de diagnostic s'il est
     * actif. Un script retiré ne s'exécute plus dans les documents suivants ; dans le document courant,
     * le changement de mode recharge la page (aucun observateur ne survit).
     */
    @SuppressLint("RequiresFeature", "JavascriptInterface")
    internal fun syncScripts(tab: BrowserTab, wv: WebView) {
        val iso = tab.isolation
        if (messageListenerSupported) {
            if (iso.pageScript && !tab.bridgeInstalled) {
                WebViewCompat.addWebMessageListener(wv, "poseidonBridge", setOf("*")) { _: WebView, message: WebMessageCompat, _: Uri, _: Boolean, reply: JavaScriptReplyProxy ->
                    handleBridgeMessage(tab, message.data, reply)
                }
                tab.bridgeInstalled = true
            } else if (!iso.pageScript && tab.bridgeInstalled) {
                WebViewCompat.removeWebMessageListener(wv, "poseidonBridge")
                tab.bridgeInstalled = false
            }
        } else if (iso.pageScript && !tab.bridgeInstalled) {
            wv.addJavascriptInterface(JsBridge(this, tab), "poseidonBridge"); tab.bridgeInstalled = true
        } else if (!iso.pageScript && tab.bridgeInstalled) {
            wv.removeJavascriptInterface("poseidonBridge"); tab.bridgeInstalled = false
        }
        if (!docStartSupported) return
        fun toggle(key: String, want: Boolean, script: () -> String) {
            val h = tab.scriptHandlers[key]
            if (want && h == null) tab.scriptHandlers[key] = WebViewCompat.addDocumentStartJavaScript(wv, script(), setOf("*"))
            else if (!want && h != null) { h.remove(); tab.scriptHandlers.remove(key) }
        }
        toggle("diag", tab.diagLive) { watchScript }
        toggle("page", iso.pageScript && messageListenerSupported) { pageScript }
        toggle("desktop", tab.desktop && iso.desktopScript) { desktopScript }
    }

    private fun desktopFallbackNeeded(tab: BrowserTab) = tab.desktop && tab.isolation.desktopScript && !docStartSupported

    /** Module de blocage actif pour cet onglet et cette page (réglages + site + isolation du mode développeur). */
    fun moduleOn(tab: BrowserTab, module: BlockModule, pageHost: String?): Boolean =
        tab.isolation.moduleOn(module) && adBlock.isActive(module, pageHost)

    private fun pageConfigJson(tab: BrowserTab, pageHost: String?): String = org.json.JSONObject().apply {
        put("overlay", moduleOn(tab, BlockModule.ANTI_OVERLAY, pageHost))
        put("clickbait", moduleOn(tab, BlockModule.ANTI_CLICKBAIT, pageHost))
        put("popup", moduleOn(tab, BlockModule.ANTI_POPUP, pageHost))
    }.toString()

    /** Avant une navigation vers [url] : applique l'agent utilisateur voulu pour ce site. */
    internal fun syncDesktop(tab: BrowserTab, wv: WebView, url: String) {
        if (!url.startsWith("http")) return
        val host = DomainUtils.hostOf(url)
        if (tab.desktopOverrideHost != host) { tab.desktopOverride = null; tab.desktopOverrideHost = null }
        val want = wantsDesktop(tab, host)
        if (want != tab.desktop) {
            tab.desktop = want
            applyViewSettings(tab, wv)
            syncScripts(tab, wv)
        }
    }

    /** Case « Version pour ordinateur » du menu : change l'agent utilisateur de l'onglet et recharge la page. */
    fun setDesktop(tab: BrowserTab, on: Boolean) {
        val wv = tab.webView ?: return
        val url = (wv.url ?: tab.url).takeIf { it.startsWith("http") } ?: return
        val host = DomainUtils.hostOf(url)
        tab.desktopOverride = on
        tab.desktopOverrideHost = host
        tab.desktop = on
        applyViewSettings(tab, wv)
        syncScripts(tab, wv)
        if (!tab.isPrivate && host != null) scope.launch { settingsRepo.rememberDesktop(host, on) }
        tab.error = null
        tab.bypassCacheOnce = true
        wv.settings.cacheMode = WebSettings.LOAD_NO_CACHE
        wv.loadUrl(url)
        message(if (on) "Version pour ordinateur activée" else "Version mobile rétablie")
    }

    private fun handleLongPress(wv: WebView, tab: BrowserTab): Boolean {
        val r = wv.hitTestResult
        return when (r.type) {
            WebView.HitTestResult.IMAGE_TYPE -> {
                longPress = LongPressTarget(tab, r.extra, null); true
            }
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                val img = r.extra
                longPress = LongPressTarget(tab, img, null)
                val handler = Handler(Looper.getMainLooper()) { m ->
                    val href = m.data?.getString("url")?.takeIf { it.startsWith("http") }
                    val cur = longPress
                    if (href != null && cur != null && cur.tab === tab && cur.imageUrl == img) longPress = cur.copy(linkUrl = href)
                    true
                }
                wv.requestFocusNodeHref(handler.obtainMessage())
                true
            }
            WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                val link = r.extra?.takeIf { it.startsWith("http") } ?: return false
                longPress = LongPressTarget(tab, null, link); true
            }
            else -> false
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
    fun createProbeWebView(context: Context, tab: BrowserTab): WebView {
        val wv = WebView(context)
        if (tab.isPrivate && privateIsolation) WebViewCompat.setProfile(wv, PRIVATE_PROFILE)
        wv.settings.javaScriptEnabled = false
        return wv
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure(wv: WebView, isPrivate: Boolean) {
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true // les décisions sont prises par Anti-Popup
            mediaPlaybackRequiresUserGesture = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            if (isPrivate && !privateIsolation) cacheMode = WebSettings.LOAD_NO_CACHE
        }
        wv.isScrollbarFadingEnabled = true
        wv.overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
    }

    @SuppressLint("RequiresFeature")
    internal fun handleBridgeMessage(tab: BrowserTab, data: String?, reply: JavaScriptReplyProxy?) {
        data ?: return
        val pageHost = DomainUtils.hostOf(tab.pageUrlForFilter ?: tab.url)
        if (data == "hello") {
            reply?.postMessage(pageConfigJson(tab, pageHost))
            return
        }
        val kind = data.substringBefore(':')
        val n = data.substringAfter(':', "1").toLongOrNull()?.coerceIn(1, 20) ?: 1
        val module = when (kind) {
            "overlay" -> BlockModule.ANTI_OVERLAY
            "clickbait" -> BlockModule.ANTI_CLICKBAIT
            "popup" -> BlockModule.ANTI_POPUP
            else -> return
        }
        if (!moduleOn(tab, module, pageHost)) return
        adBlock.record(pageHost, module, n)
        tab.logRequest("bloqué par ${module.label} (dans la page) x$n")
        main.post { tab.blockedOnPage += n.toInt() }
    }

    /** Injection de secours quand la WebView ne prend pas en charge les scripts de début de document. */
    private fun injectPageScriptIfNeeded(tab: BrowserTab, wv: WebView) {
        val cfg = pageConfigJson(tab, DomainUtils.hostOf(tab.url))
        if (desktopFallbackNeeded(tab)) wv.evaluateJavascript(desktopScript, null)
        if (tab.diagLive && !docStartSupported) wv.evaluateJavascript(watchScript, null)
        if (tab.isolation.pageScript && (!docStartSupported || !messageListenerSupported)) {
            wv.evaluateJavascript("$pageScript\n;window.__poseidon&&window.__poseidon.configure($cfg);", null)
        }
    }

    // ---------------- Mode développeur : isolation, diagnostic, ajustement ----------------

    /** Applique des bascules d'isolation à l'onglet puis recharge la page (sans cache) pour les observer. */
    fun setIsolation(tab: BrowserTab, iso: Isolation) {
        val wv = tab.webView ?: return
        tab.isolation = iso
        applyViewSettings(tab, wv)
        syncScripts(tab, wv)
        tab.logNative("Isolation : ${iso.describe()}")
        tab.bypassCacheOnce = true
        wv.settings.cacheMode = WebSettings.LOAD_NO_CACHE
        tab.error = null
        wv.reload()
    }

    /** Journal en direct : installé au début de chaque document de l'onglet et dans la page actuelle. */
    fun setDiagLive(tab: BrowserTab, on: Boolean) {
        val wv = tab.webView ?: return
        tab.diagLive = on
        syncScripts(tab, wv)
        if (on) {
            tab.logNative("Journal en direct démarré | WebView ${wv.width}x${wv.height} px")
            wv.evaluateJavascript(watchScript, null)
        } else {
            wv.evaluateJavascript("window.__poseidonDiagWatch&&window.__poseidonDiagWatch.stop();", null)
        }
    }

    /** Rapport de diagnostic complet (application + page), lu sans rien modifier à la page. */
    @SuppressLint("RequiresFeature")
    fun runDiagnostic(tab: BrowserTab, done: (String) -> Unit) {
        val wv = tab.webView ?: return done("Aucune page ouverte dans cet onglet.")
        val host = DomainUtils.hostOf(wv.url ?: tab.url)
        val st = wv.settings
        val pkg = try { WebViewCompat.getCurrentWebViewPackage(app) } catch (_: Exception) { null }
        val dm = app.resources.displayMetrics
        val native = buildString {
            appendLine("== Poséidon ${com.poseidon.browser.BuildConfig.VERSION_NAME} — diagnostic d'affichage ==")
            appendLine("Appareil : ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("WebView : ${pkg?.packageName ?: "?"} ${pkg?.versionName ?: "?"}")
            appendLine("Écran : ${dm.widthPixels}x${dm.heightPixels} px, densité ${dm.density}")
            @Suppress("DEPRECATION") val scale = wv.scale
            appendLine("Vue WebView : ${wv.width}x${wv.height} px (= ${(wv.width / dm.density).toInt()}x${(wv.height / dm.density).toInt()} dp), attachée=${wv.isAttachedToWindow}, échelle=${"%.3f".format(scale)}")
            appendLine("Mode : ${if (tab.desktop) "version pour ordinateur" else "mobile"}${if (tab.isPrivate) ", privé" else ""}")
            appendLine("Réglages WebView : useWideViewPort=${st.useWideViewPort}, loadWithOverviewMode=${st.loadWithOverviewMode}, textZoom=${st.textZoom}, " +
                "supportZoom=${st.supportZoom()}, builtInZoomControls=${st.builtInZoomControls}, domStorage=${st.domStorageEnabled}, " +
                "javaScript=${st.javaScriptEnabled}, layoutAlgorithm=${st.layoutAlgorithm}, cacheMode=${st.cacheMode}, setInitialScale=non utilisé")
            appendLine("UA configuré : ${st.userAgentString}")
            appendLine("Isolation : ${tab.isolation.describe()}")
            val inj = mutableListOf<String>()
            if (tab.bridgeInstalled) inj += "pont poseidonBridge"
            tab.scriptHandlers.keys.sorted().forEach { inj += when (it) { "page" -> "poseidon.js (début de document)"; "desktop" -> "desktop.js (début de document)"; "diag" -> "journal en direct"; else -> it } }
            if (!docStartSupported) inj += "scripts injectés en fin de chargement (WebView sans DOCUMENT_START_SCRIPT)"
            tab.fitMode?.let { inj += "ajustement d'image : $it" }
            appendLine("Injections actives : ${inj.ifEmpty { listOf("aucune") }.joinToString(", ")}")
            appendLine("Modules actifs pour ${host ?: "?"} : " + BlockModule.entries.filter { moduleOn(tab, it, host) }.joinToString { it.label }.ifEmpty { "aucun" })
            appendLine("Bloqués sur cette page : ${tab.blockedOnPage}")
        }
        val requests = synchronized(tab.requestLog) { tab.requestLog.toList() }
        val events = synchronized(tab.nativeLog) { tab.nativeLog.toList() }
        wv.evaluateJavascript(diagnosticScript) { raw ->
            val page = Isolation.unquoteJs(raw).ifBlank { "(script de diagnostic sans résultat : JavaScript indisponible sur cette page ?)" }
            done(buildString {
                append(native)
                appendLine()
                appendLine(page)
                appendLine()
                appendLine("== Évènements côté application (${events.size}) ==")
                events.takeLast(60).forEach { appendLine(it) }
                appendLine()
                appendLine("== Requêtes ${if (tab.diagLive) "de la page (journal en direct)" else "bloquées"} (${requests.size}) ==")
                if (requests.isEmpty()) appendLine("aucune")
                requests.takeLast(120).forEach { appendLine(it) }
            })
        }
    }

    /** « Ajuster l'image à l'écran » : mode = original | width | height | auto | fullscreen, ou null pour arrêter. */
    fun setFit(tab: BrowserTab, mode: String?, done: ((String) -> Unit)? = null) {
        val wv = tab.webView ?: return
        tab.fitMode = mode
        tab.fitHost = if (mode != null) DomainUtils.hostOf(wv.url ?: tab.url) else null
        if (mode == null) {
            wv.evaluateJavascript("window.__poseidonFit?window.__poseidonFit.stop():''", null)
            if (fullscreen) fullscreen = false
            done?.invoke("Ajustement retiré")
            return
        }
        if (mode == "fullscreen") fullscreen = true
        // Laisser la vue prendre sa taille plein écran avant de calculer.
        wv.postDelayed({
            wv.evaluateJavascript("$fitScript\n;window.__poseidonFit?window.__poseidonFit.apply('$mode'):'{}'") { r -> done?.invoke(Isolation.unquoteJs(r)) }
        }, if (mode == "fullscreen") 350 else 0)
    }

    /** Nouveau document du même site (lecteur sur plusieurs pages) : l'ajustement choisi est réappliqué. */
    private fun reapplyFit(tab: BrowserTab, wv: WebView, url: String) {
        val mode = tab.fitMode ?: return
        if (DomainUtils.hostOf(url) != tab.fitHost) { tab.fitMode = null; tab.fitHost = null; return }
        wv.evaluateJavascript("$fitScript\n;window.__poseidonFit.apply('$mode')", null)
    }

    // ---------------- Événements de navigation ----------------

    fun onPageStarted(tab: BrowserTab, wv: WebView, url: String) {
        val hostChanged = DomainUtils.hostOf(url) != DomainUtils.hostOf(tab.url)
        tab.url = url
        tab.pageUrlForFilter = url
        tab.isLoading = true
        tab.error = null
        tab.showHome = false
        tab.blockedOnPage = 0
        tab.pageStartedAt = System.currentTimeMillis()
        if (!tab.diagLive) synchronized(tab.requestLog) { tab.requestLog.clear() }
        if (!tab.diagLive) synchronized(tab.nativeLog) { tab.nativeLog.clear() }
        tab.logNative("onPageStarted $url | WebView ${wv.width}x${wv.height} px")
        tab.logRequest("=== page $url")
        if (hostChanged) tab.blockedRedirect = null
        updateNav(tab, wv)
    }

    fun onPageCommitVisible(tab: BrowserTab, wv: WebView) {
        tab.logNative("onPageCommitVisible | WebView ${wv.width}x${wv.height} px")
        if (desktopFallbackNeeded(tab)) wv.evaluateJavascript(desktopScript, null)
        restoreScroll(tab, wv)
    }

    fun onPageFinished(tab: BrowserTab, wv: WebView, url: String) {
        if (tab.bypassCacheOnce) {
            tab.bypassCacheOnce = false
            wv.settings.cacheMode = if (tab.isPrivate && !privateIsolation) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
        }
        tab.isLoading = false
        tab.progress = 100
        if (url.startsWith("http")) tab.url = url
        wv.title?.takeIf { it.isNotBlank() }?.let { tab.title = it }
        updateNav(tab, wv)
        tab.logNative("onPageFinished $url | WebView ${wv.width}x${wv.height} px")
        injectPageScriptIfNeeded(tab, wv)
        reapplyFit(tab, wv, url)
        restoreScroll(tab, wv)
        if (!tab.isPrivate) recordHistory(url, tab.title)
        val s = settings
        if (s.arianeEnabled && url.startsWith("http")) {
            if (s.arianeAutoDetect) {
                wv.evaluateJavascript(ArianeDetector.COUNT_CHAPTER_LINKS_JS) { r ->
                    val count = r?.trim('"')?.toDoubleOrNull()?.toInt() ?: 0
                    if (tab.url == url) ariane.onPage(tab, url, tab.title, count, true)
                }
            } else ariane.refresh(tab)
        }
        scheduleSessionSave()
    }

    fun onHistoryUpdated(tab: BrowserTab, wv: WebView, url: String) {
        tab.logNative("doUpdateVisitedHistory $url | WebView ${wv.width}x${wv.height} px")
        if (url.startsWith("http")) {
            tab.url = url
            tab.pageUrlForFilter = url
        }
        updateNav(tab, wv)
        if (settings.arianeEnabled) ariane.refresh(tab)
    }

    fun onTitle(tab: BrowserTab, url: String, title: String) {
        tab.title = title
        if (!tab.isPrivate && url.startsWith("http")) scope.launch(Dispatchers.IO) { db.history().updateTitle(url, title) }
    }

    private fun updateNav(tab: BrowserTab, wv: WebView) {
        tab.canGoBack = wv.canGoBack()
        tab.canGoForward = wv.canGoForward()
    }

    /** Rétablit la position de lecture mémorisée (onglet restauré ou réveillé). */
    private fun restoreScroll(tab: BrowserTab, wv: WebView) {
        val target = tab.pendingScrollY
        if (target <= 0) return
        var tries = 0
        val r = object : Runnable {
            override fun run() {
                if (tab.webView !== wv) return
                if (wv.scrollY < target - 20) wv.scrollTo(0, target)
                if (wv.scrollY >= target - 20 || ++tries >= 8) tab.pendingScrollY = 0
                else wv.postDelayed(this, 400)
            }
        }
        wv.postDelayed(r, 150)
    }

    private fun recordHistory(url: String, title: String) {
        if (!url.startsWith("http")) return
        scope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val last = db.history().last()
            if (last != null && last.url == url) db.history().touch(last.id, title.ifBlank { last.title }, now)
            else db.history().insert(HistoryEntity(url = url, title = title.ifBlank { url }, visitedAt = now))
            if (now % 50 == 0L) db.history().trim(5000)
        }
    }

    fun onRendererGone(tab: BrowserTab, wv: WebView) {
        // Le moteur de rendu a planté ou a été libéré par le système : on recrée l'onglet proprement.
        (wv.parent as? android.view.ViewGroup)?.removeView(wv)
        if (tab.webView === wv) tab.webView = null
        wv.destroy()
        tab.suspended = true
        if (tabs.current === tab) {
            tabs.ensureLive(tab)
            message("La page a été rechargée après un arrêt du moteur de rendu.")
        }
        tabs.notifyLive()
    }

    fun onWindowClosedByScript(window: WebView) {
        tabs.tabs.firstOrNull { it.webView === window }?.let { tabs.close(it) }
    }

    fun openInNewTab(url: String, opener: BrowserTab) {
        val tab = tabs.newTab(url, isPrivate = opener.isPrivate, select = false, afterCurrent = true)
        // Diagnostic en cours : le nouvel onglet (lecteur ouvert dans une nouvelle fenêtre) est suivi de la même façon.
        tab.isolation = opener.isolation
        tab.diagLive = opener.diagLive
        tab.logNative("Ouvert comme nouvelle fenêtre depuis ${opener.url} : chargé dans un nouvel onglet " +
            "(window.opener, sessionStorage et Referer de l'ouvreur non transmis)")
        tabs.select(tabs.indexOf(tab))
    }

    // ---------------- Actions utilisateur ----------------

    fun submit(input: String) {
        val url = UrlInput.toUrl(input, settings.searchEngine)
        if (url.isBlank()) return
        if (tabs.current == null) tabs.newTab(isPrivate = false)
        tabs.loadInCurrent(url)
    }

    fun newTab(isPrivate: Boolean) {
        tabs.newTab(if (isPrivate) "" else settings.homePage, isPrivate)
    }

    fun goBack(): Boolean {
        val tab = tabs.current ?: return false
        if (tab.showHome && tab.webView != null && tab.url.isNotBlank()) {
            tab.showHome = false; return true
        }
        val wv = tab.webView ?: return false
        if (wv.canGoBack()) {
            tab.error = null
            wv.goBack(); return true
        }
        return false
    }

    fun goForward() {
        val tab = tabs.current ?: return
        if (tab.showHome && tab.webView != null) { tab.showHome = false; return }
        tab.webView?.takeIf { it.canGoForward() }?.goForward()
    }

    fun reload() {
        val tab = tabs.current ?: return
        tab.error = null
        val wv = tab.webView ?: run { tabs.ensureLive(tab); return }
        if (tab.isLoading) wv.stopLoading() else wv.reload()
    }

    fun goHome() {
        val tab = tabs.current ?: return
        val home = settings.homePage
        if (home.isBlank() || tab.isPrivate) {
            tab.showHome = true
            tab.arianeTarget = null
        } else tabs.loadInCurrent(home)
    }

    fun toggleBookmark(tab: BrowserTab) {
        val url = tab.url
        if (url.isBlank()) return
        scope.launch {
            val dao = db.bookmarks()
            if (dao.byUrl(url) != null) {
                dao.deleteByUrl(url); message("Favori supprimé")
            } else {
                dao.insert(BookmarkEntity(url = url, title = tab.title.ifBlank { url }, createdAt = System.currentTimeMillis()))
                message("Ajouté aux favoris")
            }
        }
    }

    fun toggleFullscreen() { fullscreen = !fullscreen }

    /** Ariane : retour au sommaire (dans l'historique de l'onglet si possible, pour conserver la position). */
    fun arianeGo(tab: BrowserTab? = tabs.current) {
        tab ?: return
        val target = tab.arianeTarget ?: return
        val wv = tab.webView
        if (wv != null) {
            val list = wv.copyBackForwardList()
            for (i in list.currentIndex - 1 downTo 0) {
                if (ArianeResolver.sameUrl(list.getItemAtIndex(i).url, target.url)) {
                    wv.goBackOrForward(i - list.currentIndex)
                    return
                }
            }
        }
        tabs.loadInCurrent(target.url)
    }

    fun arianeSetCurrentAsSummary() {
        val tab = tabs.current ?: return
        if (tab.url.isBlank()) return
        ariane.setManual(tab, tab.url, tab.title)
        message("Page définie comme sommaire")
    }

    fun allowBlockedRedirect(tab: BrowserTab) {
        val r = tab.blockedRedirect ?: return
        tab.blockedRedirect = null
        if (tabs.current === tab) tabs.loadInCurrent(r.url)
    }

    // ---------------- Vidéo plein écran ----------------

    fun showCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (customView != null) { callback.onCustomViewHidden(); return }
        customView = view
        customViewCallback = callback
    }

    fun hideCustomView() {
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
    }

    fun showFileChooser(cb: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean =
        fileChooser?.invoke(cb, params) ?: false.also { cb.onReceiveValue(null) }

    // ---------------- Téléchargements ----------------

    fun download(url: String, tab: BrowserTab) =
        onDownload(url, tab.webView?.settings?.userAgentString, null, null, tab.isPrivate)

    private fun onDownload(url: String, ua: String?, cd: String?, mime: String?, isPrivate: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestStoragePermission?.invoke()
            message("Autorisez l'accès au stockage puis relancez le téléchargement.")
            return
        }
        when (val r = downloads.enqueue(url, ua, cd, mime, isPrivate)) {
            is DownloadHelper.Outcome.Unsupported -> message(r.message)
            is DownloadHelper.Outcome.Started -> {
                scope.launch { downloads.remember(r.entity) }
                message("Téléchargement : ${r.fileName}")
            }
        }
    }

    companion object {
        const val PRIVATE_PROFILE = "poseidon_private"
    }
}

/** Pont JavaScript de secours (WebView sans WEB_MESSAGE_LISTENER). */
class JsBridge(private val c: BrowserController, private val tab: BrowserTab) {
    @JavascriptInterface
    fun postMessage(data: String?) {
        if (data != "hello") c.handleBridgeMessage(tab, data, null)
    }
}
