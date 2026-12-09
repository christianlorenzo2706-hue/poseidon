package com.poseidon.browser.ui.screens

import android.content.Intent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import com.poseidon.browser.AppContainer
import com.poseidon.browser.data.BookmarkEntity
import com.poseidon.browser.data.SiteConfigEntity
import com.poseidon.browser.adblock.BlockModule
import com.poseidon.browser.adblock.DomainUtils
import com.poseidon.browser.tabs.BrowserTab
import com.poseidon.browser.ui.components.ArianeFloatingButton
import com.poseidon.browser.ui.reader.BusyOverlay
import com.poseidon.browser.ui.reader.FallbackDialog
import com.poseidon.browser.ui.reader.LongPressMenu
import com.poseidon.browser.ui.reader.ReaderScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class Panel { TABS, HISTORY, BOOKMARKS, DOWNLOADS, SHIELD, SETTINGS, ARIANE_QUICK, MENU, DIAGNOSTIC }

data class Suggestion(val title: String, val url: String, val bookmark: Boolean)

@Composable
fun BrowserScreen(container: AppContainer, activity: FragmentActivity) {
    val browser = container.browser
    val tabs = container.tabs
    val settings = browser.settings
    @Suppress("UNUSED_VARIABLE") val rev = tabs.revision
    val tab: BrowserTab? = tabs.current
    var panel by remember { mutableStateOf<Panel?>(null) }
    // Sélecteur système : images ou dossier choisis par l'utilisateur, ouverts dans le lecteur (aucune permission de stockage).
    val pickImages = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> if (uris.isNotEmpty()) container.reader.openLocal(uris.sortedWith { a, b -> com.poseidon.browser.reader.ReaderMath.naturalCompare(a.lastPathSegment ?: "", b.lastPathSegment ?: "") }, if (uris.size == 1) "Image" else "${uris.size} images") }
    val pickFolder = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) container.reader.openLocalFolder(uri) }
    var settingsStart by remember { mutableStateOf<SettingsPage?>(null) }
    var showFit by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf(TextFieldValue("")) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val immersive = browser.fullscreen

    LaunchedEffect(Unit) {
        browser.messages.collect { m ->
            val r = snackbar.showSnackbar(m.text, m.actionLabel, withDismissAction = m.actionLabel == null, duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) m.action?.invoke()
        }
    }
    // Recrée la WebView de l'onglet courant si elle a été mise en veille.
    LaunchedEffect(tab?.id, tabs.liveRevision) {
        tab?.let { if (it.webView == null && !it.showHome) tabs.ensureLive(it) }
    }

    BackHandler {
        when {
            browser.customView != null -> browser.hideCustomView()
            editing -> editing = false
            panel != null -> panel = null
            browser.goBack() -> Unit
            immersive -> browser.fullscreen = false
            else -> activity.moveTaskToBack(true)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().imePadding()) {
            if (!immersive) {
                AddressBar(
                    tab = tab,
                    editing = editing,
                    query = query,
                    modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
                    onStartEdit = {
                        val text = if (tab == null || tab.showHome) "" else tab.url
                        query = TextFieldValue(text, androidx.compose.ui.text.TextRange(0, text.length))
                        editing = true
                    },
                    onQueryChange = { query = it },
                    onSubmit = { editing = false; browser.submit(query.text) },
                    onCancel = { editing = false },
                    onShield = { panel = Panel.SHIELD },
                    onReload = { browser.reload() }
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                WebViewHost(container, tab)
                if (tab != null && (tab.showHome || (tab.webView == null && tab.url.isBlank()))) {
                    HomeScreen(container, tab, onOpen = { browser.submit(it) }, onSearch = {
                        query = TextFieldValue(""); editing = true
                    })
                }
                tab?.error?.let { err -> ErrorPanel(err, browser.online) { browser.reload() } }
                if (tab != null && tab.isLoading && !tab.showHome) {
                    LinearProgressIndicator(progress = { tab.progress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
                }
                if (!browser.online && tab?.error == null) {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(50),
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp)) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.WifiOff, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                            Text("Hors ligne", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                tab?.blockedRedirect?.let { r ->
                    RedirectBanner(r.host,
                        onOpen = { browser.allowBlockedRedirect(tab) },
                        onAllowSite = {
                            val host = DomainUtils.hostOf(tab.url)
                            if (host != null) scope.launch {
                                val cfg = container.adBlock.siteConfig(host) ?: SiteConfigEntity(host)
                                container.adBlock.setSiteConfig(cfg.copy(disabledModules = (cfg.disabledSet() + BlockModule.ANTI_REDIRECT.key).joinToString(",")))
                            }
                            browser.allowBlockedRedirect(tab)
                        },
                        onDismiss = { tab.blockedRedirect = null },
                        modifier = Modifier.align(Alignment.BottomCenter))
                }
                if (tab != null && settings.arianeEnabled && settings.arianeButton && tab.arianeTarget != null && !tab.showHome && !editing) {
                    ArianeFloatingButton(
                        xFraction = settings.arianeX, yFraction = settings.arianeY,
                        sizeDp = settings.arianeSizeDp, alpha = settings.arianeAlpha,
                        onTap = { browser.arianeGo(tab) },
                        onLongPress = { panel = Panel.ARIANE_QUICK },
                        onMoved = { x, y -> scope.launch { container.settings.setArianePosition(x, y) } }
                    )
                }
                if (tab != null && (tab.diagLive || !tab.isolation.isNormal) && !editing) {
                    // Diagnostic en cours dans cet onglet : accès direct au rapport.
                    Surface(
                        onClick = { panel = Panel.DIAGNOSTIC },
                        color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(50),
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp).alpha(0.85f)
                    ) {
                        Text(if (tab.isolation.isNormal) "Diagnostic ●" else "Diagnostic ● isolé",
                            style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
                if (immersive) {
                    IconButton(
                        onClick = { browser.fullscreen = false },
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).alpha(0.55f)
                            .background(MaterialTheme.colorScheme.surface, CircleShape)
                    ) { Icon(Icons.Default.FullscreenExit, "Quitter le plein écran") }
                }
                if (editing) {
                    Suggestions(container, query.text) { url -> editing = false; browser.submit(url) }
                }
            }
            if (!immersive) {
                BottomBar(
                    tab = tab,
                    tabCount = tabs.tabs.size,
                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                    onBack = { browser.goBack() },
                    onForward = { browser.goForward() },
                    onHome = { browser.goHome() },
                    onTabs = { tab?.let { tabs.captureThumbnail(it) }; panel = Panel.TABS },
                    onMenu = { panel = Panel.MENU }
                )
            }
        }

        when (panel) {
            Panel.TABS -> TabsPanel(container) { panel = null }
            Panel.HISTORY -> HistoryPanel(container, onOpen = { browser.submit(it); panel = null }) { panel = null }
            Panel.BOOKMARKS -> BookmarksPanel(container, onOpen = { browser.submit(it); panel = null }) { panel = null }
            Panel.DOWNLOADS -> DownloadsPanel(container, activity) { panel = null }
            Panel.SHIELD -> ShieldSheet(container, tab, onOpenSettings = { settingsStart = SettingsPage.ADBLOCK; panel = Panel.SETTINGS }) { panel = null }
            Panel.SETTINGS -> SettingsPanel(container, activity, settingsStart, onOpenDiagnostic = { settingsStart = null; panel = Panel.DIAGNOSTIC }) { panel = null; settingsStart = null }
            Panel.DIAGNOSTIC -> DiagnosticPanel(container, tab) { panel = null }
            Panel.ARIANE_QUICK -> ArianeQuickSheet(container, tab, onOpenSettings = { settingsStart = SettingsPage.ARIANE; panel = Panel.SETTINGS }) { panel = null }
            Panel.MENU -> MainMenu(
                container, tab,
                onPanel = { panel = it },
                onReader = { panel = null; tab?.let { container.reader.openFromPage(it) } },
                onFit = { panel = null; showFit = true },
                onShare = { url ->
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
                    activity.startActivity(Intent.createChooser(send, "Partager"))
                },
                onDismiss = { if (panel == Panel.MENU) panel = null },
                onOpenImages = { panel = null; pickImages.launch(arrayOf("image/*")) },
                onOpenFolder = { panel = null; pickFolder.launch(null) }
            )
            null -> Unit
        }

        if (showFit && tab != null) FitImageDialog(container, tab) { showFit = false }
        browser.longPress?.let { LongPressMenu(container, it) { browser.longPress = null } }
        container.reader.fallback?.let { FallbackDialog(container, it) }
        // une nouvelle session repart d'un état neuf (pager, position, Hermès)
        container.reader.session?.let { s -> androidx.compose.runtime.key(s) { ReaderScreen(container, activity, s) } }
        container.reader.busy?.let { BusyOverlay(it) { container.reader.cancelBusy() } }

        browser.customView?.let { view ->
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        setBackgroundColor(android.graphics.Color.BLACK)
                        (view.parent as? ViewGroup)?.removeView(view)
                        addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 64.dp))
    }
}

@Composable
private fun WebViewHost(container: AppContainer, tab: BrowserTab?) {
    val live = container.tabs.liveRevision
    val tabId = tab?.id
    val browser = container.browser
    AndroidView(
        factory = { ctx ->
            FrameLayout(ctx).apply {
                // Taille réelle de la zone web : connue du contrôleur avant la création de toute nouvelle WebView.
                addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
                    if (r - l > 0 && b - t > 0) { browser.viewportW = r - l; browser.viewportH = b - t }
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
        update = { frame ->
            @Suppress("UNUSED_VARIABLE") val trigger = live to tabId
            val wv = tab?.webView
            if (frame.childCount != 1 || frame.getChildAt(0) !== wv) {
                frame.removeAllViews()
                if (wv != null) {
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    frame.addView(wv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                    wv.onResume()
                }
            }
        }
    )
}

@Composable
private fun Suggestions(container: AppContainer, text: String, onPick: (String) -> Unit) {
    var items by remember { mutableStateOf<List<Suggestion>>(emptyList()) }
    LaunchedEffect(text) {
        delay(120)
        val q = text.trim()
        items = if (q.length < 2) emptyList() else {
            val b = container.db.bookmarks().search(q).map { Suggestion(it.title, it.url, true) }
            val h = container.db.history().search(q, 10).map { Suggestion(it.title, it.url, false) }
            (b + h).distinctBy { it.url }.take(8)
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn {
            if (text.isNotBlank()) item {
                SuggestionRow(Icons.Default.Search, "Aller à / rechercher « ${text.trim()} »", container.browser.settings.searchEngine.label) { onPick(text) }
            }
            items(items, key = { it.url }) { s ->
                SuggestionRow(if (s.bookmark) Icons.Default.Star else Icons.Default.History, s.title, s.url) { onPick(s.url) }
            }
        }
    }
}

@Composable
private fun SuggestionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ErrorPanel(message: String, online: Boolean, onRetry: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.WifiOff, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text("Page indisponible", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!online) {
                Spacer(Modifier.height(4.dp))
                Text("Pas de connexion : la page sera rechargée automatiquement au retour du réseau.", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = onRetry) { Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Réessayer") }
        }
    }
}

@Composable
private fun RedirectBanner(host: String, onOpen: () -> Unit, onAllowSite: () -> Unit, onDismiss: () -> Unit, modifier: Modifier) {
    Card(modifier.padding(12.dp).fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Redirection automatique bloquée vers $host", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Fermer") }
            }
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onAllowSite) { Text("Autoriser sur ce site") }
                TextButton(onClick = onOpen) { Text("Ouvrir") }
            }
        }
    }
}

@Composable
private fun BottomBar(
    tab: BrowserTab?, tabCount: Int, modifier: Modifier,
    onBack: () -> Unit, onForward: () -> Unit, onHome: () -> Unit, onTabs: () -> Unit, onMenu: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            val canBack = tab != null && (tab.canGoBack || (tab.showHome && tab.webView != null && tab.url.isNotBlank()))
            IconButton(onClick = onBack, enabled = canBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Précédent") }
            IconButton(onClick = onForward, enabled = tab?.canGoForward == true || (tab?.showHome == true && tab.webView != null)) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, "Suivant")
            }
            IconButton(onClick = onHome) { Icon(Icons.Default.Home, "Accueil") }
            IconButton(onClick = onTabs) {
                Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceContainer,
                    border = androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface),
                    modifier = Modifier.size(24.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(if (tabCount > 99) "∞" else tabCount.toString(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
            IconButton(onClick = onMenu) { Icon(Icons.Default.MoreVert, "Menu") }
        }
    }
}

/** Utilitaire : favoris affichés sur la page d'accueil. */
internal fun List<BookmarkEntity>.forHome() = take(8)
