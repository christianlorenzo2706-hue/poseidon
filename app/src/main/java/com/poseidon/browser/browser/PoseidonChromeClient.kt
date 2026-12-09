package com.poseidon.browser.browser

import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.View
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.poseidon.browser.adblock.BlockModule
import com.poseidon.browser.adblock.DomainUtils
import com.poseidon.browser.tabs.BrowserTab

/** Client Chrome : progression, titre, nouvelles fenêtres (Anti-Popup), vidéo plein écran, fichiers. */
class PoseidonChromeClient(private val c: BrowserController, private val tab: BrowserTab) : WebChromeClient() {

    override fun onProgressChanged(view: WebView, newProgress: Int) {
        tab.progress = newProgress
    }

    override fun onReceivedTitle(view: WebView, title: String?) {
        if (!title.isNullOrBlank()) c.onTitle(tab, view.url ?: tab.url, title)
    }

    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
        val pageHost = DomainUtils.hostOf(view.url ?: tab.url)
        val guard = c.moduleOn(tab, BlockModule.ANTI_POPUP, pageHost)
        if (guard && !isUserGesture) {
            c.adBlock.record(pageHost, BlockModule.ANTI_POPUP)
            tab.blockedOnPage++
            tab.logRequest("fenêtre BLOQUÉE par Anti-Popup (sans geste)")
            return false
        }
        // WebView temporaire servant uniquement à lire l'adresse demandée par la nouvelle fenêtre.
        val probe = c.createProbeWebView(view.context, tab)
        var handled = false
        fun handle(url: String) {
            if (handled || url.isBlank() || url == "about:blank") return
            handled = true
            val host = DomainUtils.hostOf(url)
            if (guard && c.adBlock.engine.isKnownAdHost(host)) {
                c.adBlock.record(pageHost, BlockModule.ANTI_POPUP)
                tab.blockedOnPage++
            } else {
                tab.logNative("nouvelle fenêtre -> nouvel onglet : $url")
                c.openInNewTab(url, tab)
            }
            probe.post { probe.destroy() }
        }
        probe.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                handle(r.url.toString()); return true
            }
            override fun onPageStarted(v: WebView, url: String, favicon: Bitmap?) {
                if (url != "about:blank") { v.stopLoading(); handle(url) }
            }
        }
        val transport = resultMsg.obj as WebView.WebViewTransport
        transport.webView = probe
        resultMsg.sendToTarget()
        // Fenêtres sans adresse (about:blank + document.write) : on libère la sonde après un délai.
        probe.postDelayed({ if (!handled) { handled = true; probe.destroy() } }, 5000)
        return true
    }

    override fun onCloseWindow(window: WebView) {
        c.onWindowClosedByScript(window)
    }

    override fun onShowCustomView(view: View, callback: CustomViewCallback) {
        c.showCustomView(view, callback)
    }

    override fun onHideCustomView() {
        c.hideCustomView()
    }

    override fun onShowFileChooser(webView: WebView, filePathCallback: ValueCallback<Array<Uri>>, fileChooserParams: FileChooserParams): Boolean {
        return c.showFileChooser(filePathCallback, fileChooserParams)
    }

    override fun onPermissionRequest(request: PermissionRequest) {
        // Caméra / micro non pris en charge dans cette version : refus explicite.
        request.deny()
    }

    override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback) {
        callback.invoke(origin, false, false)
    }

    override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
}
