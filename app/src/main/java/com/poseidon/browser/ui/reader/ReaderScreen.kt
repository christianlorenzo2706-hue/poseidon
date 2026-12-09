package com.poseidon.browser.ui.reader

import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.ViewDay
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.Web
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.poseidon.browser.AppContainer
import com.poseidon.browser.reader.FitMode
import com.poseidon.browser.reader.PageState
import com.poseidon.browser.reader.ReaderMode
import com.poseidon.browser.reader.ReaderSession
import com.poseidon.browser.reader.ReaderSource
import com.poseidon.browser.reader.ReadingDirection
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Lecteur plein écran et panneau de lecture rapide. */
@Composable
fun ReaderScreen(container: AppContainer, activity: FragmentActivity, session: ReaderSession) {
    val reader = container.reader
    val browser = container.browser
    val settings = browser.settings
    val scope = rememberCoroutineScope()
    val total = session.pages.size
    val webtoon = when (settings.readerMode) {
        ReaderMode.WEBTOON -> true
        ReaderMode.PAGED -> false
        ReaderMode.AUTO -> session.webtoonHint
    }
    var panel by remember { mutableStateOf(true) }
    var orientationLocked by remember { mutableStateOf(false) }
    val views = remember { HashMap<Int, PageImageView>() }
    // ---------- Hermès
    val hermes = container.hermes
    val hs = remember(session) { hermes.attach(session) }
    DisposableEffect(session) { onDispose { if (hermes.current?.session === session) hermes.detach() } }
    var popup by remember { mutableStateOf<com.poseidon.browser.hermes.RenderedBubble?>(null) }
    var zoneMode by remember { mutableStateOf(false) }
    LaunchedEffect(settings.hermesEnabled, settings.hermesMode) { hermes.onSettingsChanged() }
    // langue, moteur, source, options : les traductions affichées sont recalculées (pas au premier affichage)
    val hermesConfig = listOf(settings.hermesTarget, settings.hermesSource, settings.hermesEngine.name, settings.hermesOutsideBubbles.toString(),
        settings.hermesOpenAiUrl, settings.hermesOpenAiModel)
    var lastConfig by remember { mutableStateOf(hermesConfig) }
    LaunchedEffect(hermesConfig) { if (hermesConfig != lastConfig) { lastConfig = hermesConfig; hermes.invalidateAll() } }
    // page affichée prête (et suivantes) : traitement automatique ; aucune analyse au zoom ou au déplacement
    LaunchedEffect(session) {
        snapshotFlow {
            val i = session.index
            val st = browser.settings // lu dans le flux (et non la valeur capturée à la composition)
            listOf(i, st.hermesEnabled, st.hermesMode, st.hermesPreload) +
                (0..3).map { session.states[i + it] is PageState.Ready }
        }.distinctUntilChanged().collect { hermes.onPage(session, session.index) }
    }
    val onSourceTap: (Int, Float, Float) -> Boolean = { i, x, y ->
        val ov = hs.overlays[i]
        val w = (session.states[i] as? PageState.Ready)?.info?.width ?: 0
        val hit = if (!hermes.showOriginal) ov?.popupAt(x, y, w) else null
        when {
            hit != null -> { popup = hit; true }
            settings.hermesEnabled && settings.hermesMode == com.poseidon.browser.hermes.HermesMode.SELECTIVE -> { hermes.selectAt(session, i, x, y); true }
            else -> false
        }
    }

    // Orientation et luminosité : rétablies à la fermeture du lecteur.
    DisposableEffect(Unit) {
        val previousOrientation = activity.requestedOrientation
        onDispose {
            activity.requestedOrientation = previousOrientation
            val lp = activity.window.attributes
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            activity.window.attributes = lp
        }
    }
    LaunchedEffect(orientationLocked) {
        activity.requestedOrientation = if (orientationLocked) ActivityInfo.SCREEN_ORIENTATION_LOCKED else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    LaunchedEffect(settings.readerBrightness) {
        val lp = activity.window.attributes
        lp.screenBrightness = if (settings.readerBrightness < 0f) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        else settings.readerBrightness.coerceIn(0.02f, 1f)
        activity.window.attributes = lp
    }
    // Le panneau se masque seul après quelques secondes à l'ouverture.
    LaunchedEffect(Unit) { delay(3500); panel = false }
    LaunchedEffect(session) { reader.ensureAround(session, session.index) }

    BackHandler { reader.close() }

    val pager = rememberPagerState(initialPage = session.startIndex.coerceIn(0, (total - 1).coerceAtLeast(0))) { total }
    val list = rememberLazyListState()
    val decoder = rememberStripDecoder()
    val entries = stripEntries(session)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (!webtoon) {
            LaunchedEffect(pager) {
                if (pager.currentPage != session.index) pager.scrollToPage(session.index.coerceIn(0, total - 1))
                snapshotFlow { pager.settledPage }.distinctUntilChanged().collect { reader.onPosition(session, it, 0f) }
            }
            PagedReader(
                session, pager, settings.readerDirection, settings.readerFit, views,
                onTapZone = { x ->
                    val zones = settings.readerTapZones
                    val rtl = settings.readerDirection == ReadingDirection.RTL
                    val target = when {
                        zones && x < 0.28f -> if (rtl) pager.currentPage + 1 else pager.currentPage - 1
                        zones && x > 0.72f -> if (rtl) pager.currentPage - 1 else pager.currentPage + 1
                        else -> null
                    }
                    if (target == null) panel = !panel
                    else if (target in 0 until total) scope.launch { pager.animateScrollToPage(target) }
                },
                onRetry = { reader.load(session, it, retry = true) },
                hermes = hs, showOriginal = hermes.showOriginal, onSourceTap = onSourceTap
            )
        } else {
            // Restauration de la position puis suivi de l'avancement.
            var restored by remember(session) { mutableStateOf(false) }
            LaunchedEffect(session) {
                val start = session.index
                if (start == 0 && session.fraction == 0f) { restored = true; return@LaunchedEffect }
                val fraction = session.fraction
                snapshotFlow { session.states[start] }.first { it is PageState.Ready || it is PageState.Failed }
                val all = stripEntries(session)
                val sliceCount = all.count { it.image == start }.coerceAtLeast(1)
                val wanted = (fraction * sliceCount).toInt().coerceIn(0, sliceCount - 1)
                val idx = all.indexOfFirst { it.image == start && (it.slice == wanted || it.slice < 0) }
                if (idx > 0) list.scrollToItem(idx)
                restored = true
            }
            LaunchedEffect(list, restored) {
                if (!restored) return@LaunchedEffect
                snapshotFlow { list.firstVisibleItemIndex }.distinctUntilChanged().collect { first ->
                    val e = stripEntries(session).getOrNull(first) ?: return@collect
                    val frac = if (e.slice < 0) 0f else e.slice.toFloat() / e.sliceCount
                    reader.onPosition(session, e.image, frac)
                }
            }
            WebtoonReader(
                session, reader, list, entries, decoder, onTap = { panel = !panel }, onRetry = { reader.load(session, it, retry = true) },
                hermes = hs, showOriginal = hermes.showOriginal, onSourceTap = onSourceTap,
                selectTaps = settings.hermesEnabled && settings.hermesMode == com.poseidon.browser.hermes.HermesMode.SELECTIVE
            )
        }

        // État d'Hermès et bascule original / traduction (toujours visible quand Hermès est actif).
        if (!panel) HermesChip(container, hs, session.index, Modifier.align(Alignment.BottomStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp))
        if (zoneMode) {
            ZoneSelector(
                onZone = { a, b ->
                    zoneMode = false
                    val v = views[pager.currentPage]
                    val p1 = v?.viewToSourceCoord(minOf(a.x, b.x), minOf(a.y, b.y))
                    val p2 = v?.viewToSourceCoord(maxOf(a.x, b.x), maxOf(a.y, b.y))
                    if (p1 != null && p2 != null && p2.x - p1.x > 8 && p2.y - p1.y > 8) {
                        hermes.selectZone(session, pager.currentPage, com.poseidon.browser.hermes.Box(p1.x.toInt(), p1.y.toInt(), p2.x.toInt(), p2.y.toInt()))
                    } else browser.message("Zone trop petite.")
                },
                onCancel = { zoneMode = false }
            )
        }
        popup?.let { BubblePopup(it) { popup = null } }

        // Indicateur discret de page (masqué avec le panneau ouvert).
        if (!panel) {
            Text(
                "${session.index + 1} / $total",
                color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp,
                modifier = Modifier.align(Alignment.BottomEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        AnimatedVisibility(panel, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Surface(color = Color.Black.copy(alpha = 0.78f), contentColor = Color.White) {
                Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { reader.close() }) { Icon(Icons.Default.Close, "Fermer le lecteur") }
                    Column(Modifier.weight(1f)) {
                        Text(session.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        val src = when (session.source) {
                            ReaderSource.DETECTED -> "images détectées"
                            ReaderSource.SINGLE -> "image seule"
                            ReaderSource.MANUAL -> "sélection manuelle"
                            ReaderSource.CAPTURE -> "captures de l'affichage"
                            ReaderSource.LOCAL -> "images de l'appareil"
                        }
                        Text("Image ${session.index + 1} / $total · $src", fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f))
                    }
                    IconButton(onClick = { panel = false }) { Icon(Icons.Default.KeyboardArrowDown, "Masquer le panneau") }
                }
            }
        }

        AnimatedVisibility(panel, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            QuickPanel(
                container = container, activity = activity, session = session, webtoon = webtoon,
                orientationLocked = orientationLocked,
                onOrientation = { orientationLocked = !orientationLocked },
                onJump = { target ->
                    scope.launch {
                        if (!webtoon) pager.scrollToPage(target)
                        else {
                            reader.load(session, target)
                            val idx = entries.indexOfFirst { it.image == target }
                            if (idx >= 0) list.scrollToItem(idx)
                        }
                    }
                },
                onActualSize = { views[pager.currentPage]?.showActualSize() },
                onZone = { panel = false; zoneMode = true }
            )
        }
    }
}

@Composable
private fun QuickPanel(
    container: AppContainer,
    activity: FragmentActivity,
    session: ReaderSession,
    webtoon: Boolean,
    orientationLocked: Boolean,
    onOrientation: () -> Unit,
    onJump: (Int) -> Unit,
    onActualSize: () -> Unit,
    onZone: () -> Unit
) {
    val browser = container.browser
    val settings = browser.settings
    val repo = container.settings
    val scope = rememberCoroutineScope()
    val total = session.pages.size
    Surface(color = Color.Black.copy(alpha = 0.82f), contentColor = Color.White, shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)) {
        Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 12.dp, vertical = 8.dp)) {
            if (total > 1) {
                var drag by remember(session.index) { mutableFloatStateOf(session.index.toFloat()) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${drag.toInt() + 1}", fontSize = 12.sp, modifier = Modifier.widthIn(min = 28.dp))
                    Slider(
                        value = drag, onValueChange = { drag = it },
                        onValueChangeFinished = { onJump(drag.toInt().coerceIn(0, total - 1)) },
                        valueRange = 0f..(total - 1).toFloat(),
                        modifier = Modifier.weight(1f).height(36.dp),
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color(0xFF1FC8C2))
                    )
                    Text("$total", fontSize = 12.sp, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 28.dp))
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                val tab = session.tab
                val arianeTarget = tab?.arianeTarget
                PanelButton(Icons.AutoMirrored.Filled.MenuBook, "Sommaire", enabled = settings.arianeEnabled && arianeTarget != null) {
                    container.reader.close()
                    if (tab != null) browser.arianeGo(tab)
                }
                PanelButton(
                    if (webtoon) Icons.Default.ViewCarousel else Icons.Default.ViewDay,
                    if (webtoon) "Mode pages" else "Mode webtoon"
                ) { scope.launch { repo.setReaderMode(if (webtoon) ReaderMode.PAGED else ReaderMode.WEBTOON) } }
                PanelButton(
                    Icons.Default.SwapHoriz,
                    if (settings.readerDirection == ReadingDirection.RTL) "Sens : D → G" else "Sens : G → D",
                    enabled = !webtoon
                ) {
                    scope.launch { repo.setReaderDirection(if (settings.readerDirection == ReadingDirection.RTL) ReadingDirection.LTR else ReadingDirection.RTL) }
                }
                PanelButton(Icons.Default.AspectRatio, fitLabel(settings.readerFit), enabled = !webtoon) {
                    val next = FitMode.entries[(settings.readerFit.ordinal + 1) % FitMode.entries.size]
                    scope.launch { repo.setReaderFit(next) }
                }
                PanelButton(Icons.Default.ZoomIn, "Taille réelle", enabled = !webtoon) { onActualSize() }
                PanelButton(
                    if (orientationLocked) Icons.Default.ScreenLockRotation else Icons.Default.ScreenRotation,
                    if (orientationLocked) "Rotation bloquée" else "Rotation auto", active = orientationLocked
                ) { onOrientation() }
                PanelButton(Icons.Default.LightMode, if (settings.keepScreenOn) "Écran allumé ✓" else "Écran allumé", active = settings.keepScreenOn) {
                    scope.launch { repo.setKeepScreenOn(!settings.keepScreenOn) }
                }
                PanelButton(Icons.Default.Web, "Page d'origine", enabled = session.source != ReaderSource.CAPTURE && session.source != ReaderSource.LOCAL) {
                    container.reader.showInPage()
                }
            }
            HermesPanel(container, session, container.hermes.current, webtoon, onZone) { icon, label, enabled, active, onClick ->
                PanelButton(icon, label, enabled = enabled, active = active, onClick = onClick)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.BrightnessMedium, "Luminosité", Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                val auto = settings.readerBrightness < 0f
                var b by remember(settings.readerBrightness) { mutableFloatStateOf(if (auto) 0.5f else settings.readerBrightness) }
                Slider(
                    value = b, onValueChange = {
                        b = it
                        val w = activity.window
                        val a = w.attributes
                        a.screenBrightness = it.coerceIn(0.02f, 1f)
                        w.attributes = a
                    },
                    onValueChangeFinished = { scope.launch { repo.setReaderBrightness(b.coerceIn(0.02f, 1f)) } },
                    valueRange = 0.02f..1f, modifier = Modifier.weight(1f).height(36.dp),
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = if (auto) Color.Gray else Color(0xFF1FC8C2))
                )
                Spacer(Modifier.width(4.dp))
                Row(
                    Modifier.clickable { scope.launch { repo.setReaderBrightness(-1f) } }
                        .background(if (auto) Color(0xFF1FC8C2).copy(alpha = 0.35f) else Color.Transparent, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.BrightnessAuto, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Système", fontSize = 12.sp)
                }
            }
        }
    }
}

private fun fitLabel(f: FitMode) = when (f) {
    FitMode.AUTO -> "Ajust. auto"
    FitMode.WIDTH -> "Largeur"
    FitMode.HEIGHT -> "Hauteur"
    FitMode.PAGE -> "Page entière"
}

@Composable
private fun PanelButton(icon: ImageVector, label: String, enabled: Boolean = true, active: Boolean = false, onClick: () -> Unit) {
    val alpha = if (enabled) 1f else 0.35f
    Column(
        Modifier.width(78.dp).clickable(enabled = enabled, onClick = onClick)
            .background(if (active) Color(0xFF1FC8C2).copy(alpha = 0.3f) else Color.Transparent, RoundedCornerShape(10.dp))
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = Color.White.copy(alpha = alpha))
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 11.sp, color = Color.White.copy(alpha = alpha), textAlign = TextAlign.Center, maxLines = 2)
    }
}
