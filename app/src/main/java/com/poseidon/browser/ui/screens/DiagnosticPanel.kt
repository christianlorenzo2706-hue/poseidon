package com.poseidon.browser.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.poseidon.browser.AppContainer
import com.poseidon.browser.adblock.BlockModule
import com.poseidon.browser.browser.Isolation
import com.poseidon.browser.tabs.BrowserTab
import com.poseidon.browser.ui.components.PanelScaffold
import com.poseidon.browser.ui.components.RadioRow
import com.poseidon.browser.ui.components.SectionTitle
import com.poseidon.browser.ui.components.SwitchRow

/** Réglages → Développeur : diagnostic d'affichage de l'onglet actuel et bascules d'isolation. */
@Composable
fun DiagnosticPanel(container: AppContainer, tab: BrowserTab?, onClose: () -> Unit) {
    val browser = container.browser
    val context = LocalContext.current
    var report by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var draft by remember(tab) { mutableStateOf(tab?.isolation ?: Isolation.NORMAL) }
    var step by remember(tab) { mutableIntStateOf(-1) }
    val steps = remember { Isolation.progressiveSteps() }

    fun analyse() {
        val t = tab ?: return
        running = true
        browser.runDiagnostic(t) { report = it; running = false }
    }
    LaunchedEffect(tab) { analyse() }

    PanelScaffold("Diagnostic d'affichage", onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            if (tab?.webView == null) {
                Text("Aucune page ouverte dans l'onglet actuel.", Modifier.padding(16.dp))
                return@Column
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { analyse() }, enabled = !running) { Text(if (running) "Analyse…" else "Analyser") }
                OutlinedButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Diagnostic Poséidon", report))
                    browser.message("Diagnostic copié")
                }, enabled = report.isNotBlank()) { Text("Copier") }
                OutlinedButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                        .putExtra(Intent.EXTRA_SUBJECT, "Diagnostic Poséidon")
                    context.startActivity(Intent.createChooser(send, "Partager le diagnostic"))
                }, enabled = report.isNotBlank()) { Text("Partager") }
            }
            SwitchRow(
                "Journal en direct",
                "Note chaque ajout ou changement d'image, chargement, redimensionnement, navigation hash / pushState et requête, " +
                    "avec la taille du viewport à cet instant. Activez-le, fermez ce panneau, reproduisez (galerie → lecteur → page suivante), puis revenez sur « Analyser ».",
                checked = tab.diagLive
            ) { browser.setDiagLive(tab, it) }

            SectionTitle("Résultat")
            SelectionContainer {
                Text(
                    report.ifBlank { "…" },
                    fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp,
                    modifier = Modifier.padding(horizontal = 12.dp).horizontalScroll(rememberScrollState())
                )
            }

            SectionTitle("Isolation (onglet actuel, temporaire)")
            Text("En cours : ${tab.isolation.describe()}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
            SwitchRow("Agent utilisateur natif de la WebView", checked = draft.nativeUa) { draft = draft.copy(nativeUa = it) }
            SwitchRow("Script de page (Anti-Overlay / Clickbait / Popup)", checked = draft.pageScript) { draft = draft.copy(pageScript = it) }
            SwitchRow("desktop.js (version pour ordinateur uniquement)", checked = draft.desktopScript) { draft = draft.copy(desktopScript = it) }
            SwitchRow("useWideViewPort", checked = draft.wideViewPort) { draft = draft.copy(wideViewPort = it) }
            SwitchRow("loadWithOverviewMode", checked = draft.overviewMode) { draft = draft.copy(overviewMode = it) }
            BlockModule.entries.forEach { m ->
                SwitchRow(m.label, checked = m !in draft.disabledModules) { on ->
                    draft = draft.copy(disabledModules = if (on) draft.disabledModules - m else draft.disabledModules + m)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { step = -1; browser.setIsolation(tab, draft) }) { Text("Appliquer et recharger") }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { draft = Isolation.MINIMAL; step = 0; browser.setIsolation(tab, Isolation.MINIMAL) }) { Text("Config. minimale") }
                OutlinedButton(onClick = { draft = Isolation.NORMAL; step = -1; browser.setIsolation(tab, Isolation.NORMAL) }) { Text("Tout réactiver") }
            }
            val next = step + 1
            OutlinedButton(
                onClick = {
                    val (_, iso) = steps[next.coerceAtMost(steps.lastIndex)]
                    step = next.coerceAtMost(steps.lastIndex); draft = iso; browser.setIsolation(tab, iso)
                },
                enabled = next <= steps.lastIndex,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(if (next <= steps.lastIndex) "Réactivation progressive ${next + 1}/${steps.size} : ${steps[next].first}" else "Réactivation progressive terminée")
            }
            Text(
                "Méthode : « Config. minimale », vérifier l'image ; puis réactiver étape par étape en vérifiant après chaque rechargement. " +
                    "La première étape qui rapetisse l'image désigne la brique responsable.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}

/** Menu « Ajuster l'image à l'écran » (secours manuel ciblé sur l'image du lecteur du site). */
@Composable
fun FitImageDialog(container: AppContainer, tab: BrowserTab, onDismiss: () -> Unit) {
    val browser = container.browser
    val options = listOf(
        "auto" to "Automatique", "width" to "Largeur de l'écran", "height" to "Hauteur de l'écran",
        "original" to "Taille originale", "fullscreen" to "Plein écran"
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajuster l'image à l'écran") },
        text = {
            Column {
                Text("Agit seulement sur l'image du lecteur de la page (proportions conservées, défilement possible, résolution d'origine).",
                    style = MaterialTheme.typography.bodySmall)
                options.forEach { (key, label) ->
                    RadioRow(label, selected = tab.fitMode == key) {
                        browser.setFit(tab, key) { r -> browser.message(fitMessage(r)) }
                        onDismiss()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { browser.setFit(tab, null) { browser.message(it) }; onDismiss() }, enabled = tab.fitMode != null) { Text("Retirer l'ajustement") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Fermer") } }
    )
}

private fun fitMessage(json: String): String = when {
    json.contains("erreur") -> "Aucune image de lecture trouvée sur cette page"
    json.contains("attente") -> "Image en cours de chargement : l'ajustement sera appliqué à son arrivée"
    json.contains("agrandie") -> "Image ajustée (le site ne propose pas de version plus grande)"
    else -> "Image ajustée à l'écran"
}
