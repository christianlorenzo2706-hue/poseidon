package com.poseidon.browser.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.poseidon.browser.AppContainer
import com.poseidon.browser.hermes.HermesController
import com.poseidon.browser.hermes.HermesMode
import com.poseidon.browser.hermes.HermesPageState
import com.poseidon.browser.hermes.RenderedBubble
import com.poseidon.browser.hermes.translation.Languages
import com.poseidon.browser.reader.PageState
import com.poseidon.browser.reader.ReaderSession
import kotlinx.coroutines.launch

private val Accent = Color(0xFF1FC8C2)

/** Texte d'état réel de la page courante (jamais de valeur inventée). */
fun hermesStatus(container: AppContainer, hs: HermesController.HermesSession?, index: Int): String {
    val s = container.browser.settings
    if (!s.hermesEnabled) return "Hermès désactivé"
    if (s.hermesMode == HermesMode.ORIGINAL) return "Hermès · mode Original (aucune analyse)"
    val st = hs?.states?.get(index)
    val pair = "→ ${s.hermesTarget.uppercase()}"
    return when (st) {
        null, HermesPageState.Idle -> when (s.hermesMode) {
            HermesMode.MANUAL -> "Hermès · Manuel $pair · « Traduire la page » pour lancer"
            HermesMode.SELECTIVE -> "Hermès · Sélectif $pair · touchez une bulle"
            else -> "Hermès · Automatique $pair · en attente de l'image"
        }
        is HermesPageState.Working -> "Hermès · ${st.step}"
        is HermesPageState.Failed -> "Hermès · ${st.message}"
        is HermesPageState.Done -> buildString {
            append("Hermès · ").append(st.engineLabel).append(" · ").append(st.sourceLang.uppercase()).append(' ').append(pair)
            append(" · ").append(st.bubbles.size).append(if (st.bubbles.size > 1) " bulles" else " bulle")
            val pops = st.bubbles.count { !it.fit.fits }
            if (pops > 0) append(" (").append(pops).append(" en pastille)")
            if (st.skipped > 0) append(" · ").append(st.skipped).append(" ignorée(s)")
            st.note?.let { append(" · ").append(it) }
        }
    }
}

/** Pastille discrète : état d'Hermès et bascule instantanée original / traduction. */
@Composable
fun HermesChip(container: AppContainer, hs: HermesController.HermesSession?, index: Int, modifier: Modifier) {
    val hermes = container.hermes
    val s = container.browser.settings
    if (!s.hermesEnabled || s.hermesMode == HermesMode.ORIGINAL) return
    val st = hs?.states?.get(index)
    val hasOverlay = hs?.overlays?.get(index) != null
    val label = when {
        st is HermesPageState.Working -> "Hermès…"
        st is HermesPageState.Failed -> "Hermès : échec"
        hasOverlay && hermes.showOriginal -> "Original"
        hasOverlay -> "Traduit"
        st is HermesPageState.Done -> "Hermès : rien à traduire"
        else -> "Hermès"
    }
    Row(
        modifier.background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .clickable(enabled = hasOverlay) { hermes.showOriginal = !hermes.showOriginal }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Translate, null, tint = if (hasOverlay && !hermes.showOriginal) Accent else Color.White.copy(alpha = 0.7f), modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
    }
}

/** Commandes Hermès du panneau rapide (§9) : activation, mode, langue, original, nouvelle tentative, zone, glossaire. */
@Composable
fun HermesPanel(
    container: AppContainer,
    session: ReaderSession,
    hs: HermesController.HermesSession?,
    webtoon: Boolean,
    onZone: () -> Unit,
    panelButton: @Composable (androidx.compose.ui.graphics.vector.ImageVector, String, Boolean, Boolean, () -> Unit) -> Unit
) {
    val hermes = container.hermes
    val s = container.browser.settings
    val repo = container.settings
    val scope = rememberCoroutineScope()
    val index = session.index
    var languages by remember { mutableStateOf(false) }
    var glossary by remember { mutableStateOf(false) }
    val ready = session.states[index] is PageState.Ready
    val st = hs?.states?.get(index)
    val on = s.hermesEnabled
    Column {
        Text(
            hermesStatus(container, hs, index), fontSize = 11.sp, color = if (st is HermesPageState.Failed) Color(0xFFFFB4A9) else Color.White.copy(alpha = 0.75f),
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            panelButton(Icons.Default.Translate, if (on) "Hermès ✓" else "Hermès", true, on) {
                scope.launch { repo.setHermesEnabled(!on) }
            }
            panelButton(Icons.Default.Tune, "Mode : ${s.hermesMode.label}", on, false) {
                val next = HermesMode.entries[(s.hermesMode.ordinal + 1) % HermesMode.entries.size]
                scope.launch { repo.setHermesMode(next) }
            }
            panelButton(Icons.Default.Language, "Langue : ${Languages.name(s.hermesTarget)}", on, false) { languages = true }
            panelButton(Icons.Default.CompareArrows, if (hermes.showOriginal) "Voir la traduction" else "Voir l'original",
                on && hs?.overlays?.get(index) != null, hermes.showOriginal) { hermes.showOriginal = !hermes.showOriginal }
            if (s.hermesMode == HermesMode.MANUAL) {
                panelButton(Icons.Default.TouchApp, "Traduire la page", on && ready && st !is HermesPageState.Working, false) { hermes.translatePage(session, index) }
            }
            if (s.hermesMode == HermesMode.SELECTIVE) {
                panelButton(Icons.Default.CropFree, if (webtoon) "Zone (mode pages)" else "Tracer une zone", on && ready && !webtoon, false) { onZone() }
            }
            panelButton(Icons.Default.Refresh, "Nouvelle tentative",
                on && ready && s.hermesMode != HermesMode.ORIGINAL && (st is HermesPageState.Done || st is HermesPageState.Failed), false) {
                hermes.translatePage(session, index, retry = true)
            }
            panelButton(Icons.Default.Spellcheck, "Glossaire", on, false) { glossary = true }
        }
    }
    if (languages) LanguageDialog(s.hermesTarget, onPick = { code -> languages = false; scope.launch { repo.setHermesTarget(code) } }) { languages = false }
    if (glossary) GlossaryDialog(container, session) { glossary = false }
}

@Composable
fun LanguageDialog(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Langue de traduction") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Languages.names.forEach { (code, name) ->
                    Text(
                        (if (code == current) "● " else "○ ") + name,
                        fontWeight = if (code == current) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.fillMaxWidth().clickable { onPick(code) }.padding(vertical = 10.dp)
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } }
    )
}

/** Glossaire de la série : noms propres et termes imposés (utilisés hors ligne et en ligne). */
@Composable
fun GlossaryDialog(container: AppContainer, session: ReaderSession, onDismiss: () -> Unit) {
    val hermes = container.hermes
    val scope = rememberCoroutineScope()
    val terms by remember(session) { hermes.observeGlossary(session) }.collectAsState(initial = emptyList())
    var src by remember { mutableStateOf("") }
    var dst by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Glossaire de la série") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text("Série : ${hermes.seriesKey(session)}", fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Le terme d'origine (tel que reconnu sur la page) sera toujours traduit par le terme imposé. Laissez le second champ vide pour conserver un nom propre tel quel.", fontSize = 12.sp)
                Spacer(Modifier.size(8.dp))
                if (terms.isEmpty()) Text("Aucun terme.", fontSize = 13.sp)
                terms.forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${t.source} → ${t.target.ifBlank { t.source }}", Modifier.weight(1f), fontSize = 14.sp)
                        IconButton(onClick = { scope.launch { hermes.removeGlossary(session, t.source); hermes.invalidateAll() } }) {
                            Icon(Icons.Default.Delete, "Supprimer")
                        }
                    }
                }
                OutlinedTextField(src, { src = it }, label = { Text("Terme d'origine") }, singleLine = true)
                OutlinedTextField(dst, { dst = it }, label = { Text("Traduction imposée") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = src.isNotBlank(), onClick = {
                scope.launch { hermes.addGlossary(session, src, dst); src = ""; dst = ""; hermes.invalidateAll() }
            }) { Text("Ajouter") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Fermer") } }
    )
}

/** Traduction d'une bulle trop petite pour l'accueillir lisiblement (ouverte par la pastille). */
@Composable
fun BubblePopup(b: RenderedBubble, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Traduction") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(b.translated, fontSize = 17.sp)
                Spacer(Modifier.size(12.dp))
                Text("Original : ${b.original}", fontSize = 13.sp, color = Color.Gray)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } }
    )
}

/** Tracé d'une zone rectangulaire (mode Sélectif) ; coordonnées renvoyées en pixels de la vue. */
@Composable
fun ZoneSelector(onZone: (Offset, Offset) -> Unit, onCancel: () -> Unit) {
    var start by remember { mutableStateOf<Offset?>(null) }
    var end by remember { mutableStateOf<Offset?>(null) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f))
        .pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { start = it; end = it },
                onDrag = { c, d -> c.consume(); end = (end ?: c.position) + d },
                onDragEnd = { val a = start; val b = end; if (a != null && b != null) onZone(a, b) else onCancel() },
                onDragCancel = onCancel
            )
        }) {
        Canvas(Modifier.fillMaxSize()) {
            val a = start; val b = end
            if (a != null && b != null) {
                val tl = Offset(minOf(a.x, b.x), minOf(a.y, b.y))
                drawRect(Accent, tl, Size(kotlin.math.abs(a.x - b.x), kotlin.math.abs(a.y - b.y)), style = Stroke(width = 3.dp.toPx()))
            }
        }
        Text("Tracez un rectangle autour du texte à traduire", color = Color.White,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp)).padding(8.dp))
        TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp)) { Text("Annuler", color = Color.White) }
    }
}
