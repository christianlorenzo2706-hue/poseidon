package com.poseidon.browser.tabs

import android.os.Bundle
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import com.poseidon.browser.ariane.ArianeResolver
import java.util.UUID

/** Redirection bloquée par Anti-Redirect, proposée à l'utilisateur. */
data class BlockedRedirect(val url: String, val host: String)

/**
 * Un onglet. L'état observable (titre, adresse, progression…) est lu par Compose ;
 * la WebView peut être détruite (onglet en veille) puis recréée à partir de [savedState].
 */
class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val isPrivate: Boolean,
    initialUrl: String = "",
    initialTitle: String = ""
) {
    var url by mutableStateOf(initialUrl)
    var title by mutableStateOf(initialTitle)
    var progress by mutableIntStateOf(100)
    var isLoading by mutableStateOf(false)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var blockedOnPage by mutableIntStateOf(0)
    var thumbnail by mutableStateOf<ImageBitmap?>(null)
    var showHome by mutableStateOf(initialUrl.isBlank())
    var error by mutableStateOf<String?>(null)
    var blockedRedirect by mutableStateOf<BlockedRedirect?>(null)
    var arianeTarget by mutableStateOf<ArianeResolver.Target?>(null)
    var suspended by mutableStateOf(false)
    /** Version pour ordinateur active dans cet onglet. */
    var desktop by mutableStateOf(false)
    /** Choix explicite de l'utilisateur pour [desktopOverrideHost] (prioritaire sur les réglages). */
    var desktopOverride: Boolean? = null
    var desktopOverrideHost: String? = null
    /** Le prochain chargement ignore le cache HTTP (changement d'agent utilisateur). */
    var bypassCacheOnce = false

    /** WebView vivante, ou null si l'onglet est en veille / jamais chargé. */
    var webView: WebView? = null
    /** Historique arrière/avant et état sauvegardés lors de la mise en veille. */
    var savedState: Bundle? = null
    /** Position de lecture à rétablir après rechargement. */
    var pendingScrollY: Int = 0
    var lastActive: Long = System.currentTimeMillis()

    /** Mémoire Ariane de l'onglet. */
    var arianeMemory: ArianeResolver.TabMemory? = null
    var lastNonChapter: ArianeResolver.TabMemory? = null
    /** Dernier geste utilisateur (ms) pour distinguer une redirection voulue d'une redirection forcée. */
    @Volatile var lastUserGestureAt: Long = 0
    @Volatile var pageUrlForFilter: String? = initialUrl.ifBlank { null }
}

data class ClosedTab(val url: String, val title: String, val state: Bundle?, val position: Int, val scrollY: Int)
