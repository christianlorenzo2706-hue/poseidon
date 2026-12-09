package com.poseidon.browser.browser

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.poseidon.browser.adblock.BlockModule
import com.poseidon.browser.adblock.DomainUtils
import com.poseidon.browser.adblock.FilterEngine
import com.poseidon.browser.tabs.BlockedRedirect
import com.poseidon.browser.tabs.BrowserTab
import java.io.ByteArrayInputStream

/** Client WebView : blocage réseau, Anti-Redirect, suivi de navigation et erreurs. */
class PoseidonWebViewClient(private val c: BrowserController, private val tab: BrowserTab) : WebViewClient() {
    private val main = Handler(Looper.getMainLooper())

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val url = request.url.toString()
        if (request.isForMainFrame) {
            tab.pageUrlForFilter = url
            return null
        }
        val pageHost = DomainUtils.hostOf(tab.pageUrlForFilter)
        val accept = request.requestHeaders?.entries?.firstOrNull { it.key.equals("Accept", true) }?.value
        val module = c.adBlock.engine.shouldBlock(FilterEngine.Request(url, pageHost, false, accept)) {
            c.moduleOn(tab, it, pageHost)
        }
        if (module == null) {
            if (tab.diagLive) tab.logRequest("ok ${request.method} $url")
            return null
        }
        c.adBlock.record(pageHost, module)
        tab.logRequest("BLOQUÉ par ${module.label} : $url")
        main.post { tab.blockedOnPage++ }
        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val blocked = decide(view, request)
        // Navigation acceptée vers un autre site : agent utilisateur (mobile / ordinateur) de ce site.
        if (!blocked && request.isForMainFrame) c.syncDesktop(tab, view, request.url.toString())
        return blocked
    }

    private fun decide(view: WebView, request: WebResourceRequest): Boolean {
        val uri = request.url
        val url = uri.toString()
        val scheme = uri.scheme?.lowercase() ?: return false
        val currentUrl = view.url ?: tab.url
        val pageHost = DomainUtils.hostOf(currentUrl)
        val redirectGuard = c.moduleOn(tab, BlockModule.ANTI_REDIRECT, pageHost)

        if (scheme != "http" && scheme != "https") {
            if (scheme == "about" || scheme == "data" || scheme == "blob" || scheme == "javascript") return false
            if (!request.isForMainFrame) return true
            if (redirectGuard && !request.hasGesture()) {
                c.adBlock.record(pageHost, BlockModule.ANTI_REDIRECT)
                tab.blockedOnPage++
                return true
            }
            openExternal(view, url)
            return true
        }
        if (!request.isForMainFrame || !redirectGuard || currentUrl.isNullOrBlank() || currentUrl.startsWith("about:")) return false

        val targetHost = DomainUtils.hostOf(url)
        val known = c.adBlock.engine.isKnownAdHost(targetHost)
        val block = when {
            request.isRedirect -> known // redirection serveur : bloquée seulement vers une régie connue
            request.hasGesture() -> known
            DomainUtils.isSameSite(targetHost, pageHost) -> false
            else -> true // changement de site forcé par un script, sans action de l'utilisateur
        }
        if (block && targetHost != null) {
            c.adBlock.record(pageHost, BlockModule.ANTI_REDIRECT)
            tab.blockedOnPage++
            tab.logRequest("navigation BLOQUÉE par Anti-Redirect : $url")
            if (!known) tab.blockedRedirect = BlockedRedirect(url, targetHost)
            return true
        }
        return false
    }

    private fun openExternal(view: WebView, url: String) {
        try {
            val intent = if (url.startsWith("intent:")) {
                Intent.parseUri(url, Intent.URI_INTENT_SCHEME).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    component = null
                    selector = null
                }
            } else Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
            try {
                view.context.startActivity(intent)
            } catch (e: ActivityNotFoundException) {
                val fallback = intent.getStringExtra("browser_fallback_url")
                if (fallback != null && (fallback.startsWith("https://") || fallback.startsWith("http://"))) view.loadUrl(fallback)
                else c.message("Aucune application ne peut ouvrir ce lien.")
            }
        } catch (e: Exception) {
            c.message("Lien non pris en charge.")
        }
    }

    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
        c.onPageStarted(tab, view, url)
    }

    override fun onPageCommitVisible(view: WebView, url: String) {
        c.onPageCommitVisible(tab, view)
    }

    override fun onPageFinished(view: WebView, url: String) {
        c.onPageFinished(tab, view, url)
    }

    override fun onScaleChanged(view: WebView, oldScale: Float, newScale: Float) {
        tab.logNative("onScaleChanged %.3f -> %.3f".format(oldScale, newScale))
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
        c.onHistoryUpdated(tab, view, url)
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (!request.isForMainFrame) return
        val msg = when (error.errorCode) {
            ERROR_HOST_LOOKUP -> "Adresse introuvable ou pas de connexion Internet."
            ERROR_CONNECT, ERROR_TIMEOUT -> "Connexion impossible au serveur."
            ERROR_FAILED_SSL_HANDSHAKE -> "Échec de la connexion sécurisée."
            ERROR_UNSUPPORTED_SCHEME -> "Type d'adresse non pris en charge."
            else -> error.description?.toString() ?: "Erreur de chargement."
        }
        tab.error = msg
    }

    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        handler.cancel()
        if (error.url == view.url || error.url == tab.url || tab.isLoading) {
            tab.error = "Certificat de sécurité non valide : la page a été bloquée pour votre protection."
        }
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        c.onRendererGone(tab, view)
        return true
    }
}
