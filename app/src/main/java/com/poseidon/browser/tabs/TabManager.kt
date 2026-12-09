package com.poseidon.browser.tabs

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import com.poseidon.browser.data.TabSessionDao
import com.poseidon.browser.data.TabSessionEntity

/**
 * Gestionnaire d'onglets : création, fermeture, duplication, réorganisation,
 * restauration, mise en veille des onglets inactifs et sauvegarde de session.
 */
class TabManager(private val sessionDao: TabSessionDao) {
    val tabs = mutableStateListOf<BrowserTab>()
    var currentIndex by mutableIntStateOf(-1)
        private set
    val closed = ArrayDeque<ClosedTab>()
    var closedCount by mutableIntStateOf(0)
        private set
    var maxLiveTabs = 3

    /** Fabrique de WebView fournie par l'activité (contexte d'activité requis). */
    var webViewFactory: ((BrowserTab) -> WebView)? = null
    /** Appelé quand la WebView d'un onglet change (création / destruction). */
    var onLiveChanged: (() -> Unit)? = null
    var onSessionChanged: (() -> Unit)? = null
    var onLastPrivateClosed: (() -> Unit)? = null
    /** Appelé juste avant un chargement demandé par l'utilisateur (agent utilisateur du site de destination). */
    var beforeLoad: ((BrowserTab, WebView, String) -> Unit)? = null

    val current: BrowserTab? get() = tabs.getOrNull(currentIndex)
    var revision by mutableIntStateOf(0)
        private set
    /** Incrémenté à chaque création / destruction de WebView (lu par l'hôte Compose). */
    var liveRevision by mutableIntStateOf(0)
        private set

    fun notifyLive() {
        liveRevision++
        onLiveChanged?.invoke()
    }

    private fun changed() {
        revision++
        onSessionChanged?.invoke()
    }

    fun indexOf(tab: BrowserTab) = tabs.indexOf(tab)

    fun newTab(url: String = "", isPrivate: Boolean, select: Boolean = true, afterCurrent: Boolean = false): BrowserTab {
        val tab = BrowserTab(isPrivate = isPrivate, initialUrl = url)
        val pos = if (afterCurrent && currentIndex >= 0) currentIndex + 1 else tabs.size
        tabs.add(pos, tab)
        if (select) select(pos) else if (pos <= currentIndex) currentIndex++
        changed()
        return tab
    }

    fun select(index: Int) {
        if (index !in tabs.indices) return
        current?.let { prev -> if (prev !== tabs[index]) captureThumbnail(prev) }
        currentIndex = index
        val tab = tabs[index]
        tab.lastActive = System.currentTimeMillis()
        ensureLive(tab)
        trimLiveTabs()
        changed()
    }

    /** Recrée la WebView d'un onglet en veille (ou jamais chargé). */
    fun ensureLive(tab: BrowserTab): WebView? {
        tab.webView?.let { return it }
        if (tab.url.isBlank() && tab.savedState == null) return null
        val factory = webViewFactory ?: return null
        val wv = factory(tab)
        tab.webView = wv
        tab.suspended = false
        val state = tab.savedState
        if (state != null && wv.restoreState(state) != null) {
            tab.savedState = null
        } else {
            tab.savedState = null
            wv.loadUrl(tab.url)
        }
        notifyLive()
        return wv
    }

    fun loadInCurrent(url: String) {
        val tab = current ?: return
        tab.showHome = false
        tab.error = null
        val wv = tab.webView ?: run {
            tab.url = url
            ensureLive(tab)
            trimLiveTabs()
            return
        }
        beforeLoad?.invoke(tab, wv, url)
        wv.loadUrl(url)
    }

    /** Met en veille les onglets inactifs au-delà de [maxLiveTabs] (le plus ancien d'abord). */
    fun trimLiveTabs() {
        val cur = current
        val live = tabs.filter { it.webView != null && it !== cur }.sortedBy { it.lastActive }
        val excess = live.size - (maxLiveTabs - 1).coerceAtLeast(0)
        if (excess > 0) live.take(excess).forEach { suspend(it) }
    }

    /** Met en veille tous les onglets sauf l'onglet courant (mémoire faible). */
    fun suspendBackground() {
        val cur = current
        tabs.filter { it !== cur && it.webView != null }.forEach { suspend(it) }
    }

    fun suspendInactiveFor(ms: Long) {
        val now = System.currentTimeMillis()
        val cur = current
        tabs.filter { it !== cur && it.webView != null && now - it.lastActive > ms }.forEach { suspend(it) }
    }

    fun suspend(tab: BrowserTab) {
        val wv = tab.webView ?: return
        captureThumbnail(tab)
        val b = Bundle()
        wv.saveState(b)
        tab.savedState = b
        tab.pendingScrollY = wv.scrollY
        tab.webView = null
        tab.suspended = true
        (wv.parent as? android.view.ViewGroup)?.removeView(wv)
        wv.stopLoading()
        wv.destroy()
        notifyLive()
    }

    /** Détruit toutes les WebView (fermeture de l'activité) en conservant leur état. */
    fun suspendAll() {
        tabs.forEach { suspend(it) }
    }

    fun close(tab: BrowserTab) {
        val index = tabs.indexOf(tab)
        if (index < 0) return
        val wv = tab.webView
        if (!tab.isPrivate && (tab.url.isNotBlank())) {
            val state = wv?.let { Bundle().also { b -> it.saveState(b) } } ?: tab.savedState
            closed.addLast(ClosedTab(tab.url, tab.title, state, index, wv?.scrollY ?: tab.pendingScrollY))
            while (closed.size > 20) closed.removeFirst()
            closedCount = closed.size
        }
        tab.webView = null
        wv?.let { (it.parent as? android.view.ViewGroup)?.removeView(it); it.destroy() }
        tabs.removeAt(index)
        when {
            tabs.isEmpty() -> currentIndex = -1
            index < currentIndex -> currentIndex--
            index == currentIndex -> select(index.coerceAtMost(tabs.lastIndex))
        }
        if (tab.isPrivate && tabs.none { it.isPrivate }) onLastPrivateClosed?.invoke()
        notifyLive()
        changed()
    }

    fun closeAll(privateOnly: Boolean = false) {
        tabs.filter { !privateOnly || it.isPrivate }.toList().forEach { close(it) }
    }

    fun reopenClosed(): BrowserTab? {
        val c = closed.removeLastOrNull() ?: return null
        closedCount = closed.size
        val tab = BrowserTab(isPrivate = false, initialUrl = c.url, initialTitle = c.title)
        tab.savedState = c.state
        tab.pendingScrollY = c.scrollY
        tab.showHome = false
        val pos = c.position.coerceIn(0, tabs.size)
        tabs.add(pos, tab)
        select(pos)
        changed()
        return tab
    }

    fun duplicate(tab: BrowserTab): BrowserTab {
        val copy = BrowserTab(isPrivate = tab.isPrivate, initialUrl = tab.url, initialTitle = tab.title)
        copy.showHome = tab.showHome
        copy.arianeMemory = tab.arianeMemory
        val wv = tab.webView
        copy.savedState = wv?.let { Bundle().also { b -> it.saveState(b) } } ?: tab.savedState?.let { Bundle(it) }
        copy.pendingScrollY = wv?.scrollY ?: tab.pendingScrollY
        copy.thumbnail = tab.thumbnail
        copy.suspended = true
        val pos = tabs.indexOf(tab) + 1
        tabs.add(pos, copy)
        if (pos <= currentIndex) currentIndex++
        changed()
        return copy
    }

    fun move(from: Int, to: Int) {
        if (from !in tabs.indices || to !in tabs.indices || from == to) return
        val cur = current
        val t = tabs.removeAt(from)
        tabs.add(to, t)
        currentIndex = tabs.indexOf(cur)
        changed()
    }

    fun captureThumbnail(tab: BrowserTab) {
        val wv = tab.webView ?: return
        if (wv.width <= 0 || wv.height <= 0 || tab.showHome) return
        try {
            val scale = 0.3f
            val bmp = Bitmap.createBitmap((wv.width * scale).toInt().coerceAtLeast(1), (wv.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.RGB_565)
            val c = Canvas(bmp)
            c.scale(scale, scale)
            c.translate(-wv.scrollX.toFloat(), -wv.scrollY.toFloat())
            wv.draw(c)
            tab.thumbnail = bmp.asImageBitmap()
        } catch (_: Throwable) {
        }
    }

    // ---------- Session ----------

    suspend fun saveSession() {
        val normal = tabs.filter { !it.isPrivate && (it.url.isNotBlank()) }
        val cur = current
        sessionDao.replace(normal.mapIndexed { i, t ->
            TabSessionEntity(t.id, t.url, t.title, i, t.webView?.scrollY ?: t.pendingScrollY, t === cur, t.arianeMemory?.url)
        })
    }

    fun snapshotForSave(): List<TabSessionEntity> {
        val cur = current
        return tabs.filter { !it.isPrivate && it.url.isNotBlank() }.mapIndexed { i, t ->
            TabSessionEntity(t.id, t.url, t.title, i, t.webView?.scrollY ?: t.pendingScrollY, t === cur, t.arianeMemory?.url)
        }
    }

    suspend fun restoreSession(): Boolean {
        val saved = sessionDao.all()
        if (saved.isEmpty()) return false
        saved.forEach { s ->
            val tab = BrowserTab(id = s.id, isPrivate = false, initialUrl = s.url, initialTitle = s.title)
            tab.pendingScrollY = s.scrollY
            tab.suspended = true
            s.arianeUrl?.let { u ->
                val a = com.poseidon.browser.ariane.ArianeDetector.analyze(u)
                a.host?.let { h -> tab.arianeMemory = com.poseidon.browser.ariane.ArianeResolver.TabMemory(h, a.seriesSlug, u, u) }
            }
            tabs.add(tab)
        }
        val sel = saved.indexOfFirst { it.selected }.coerceAtLeast(0)
        currentIndex = sel
        revision++
        return true
    }
}
