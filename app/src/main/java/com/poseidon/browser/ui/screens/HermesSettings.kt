package com.poseidon.browser.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.mlkit.nl.translate.TranslateLanguage
import com.poseidon.browser.AppContainer
import com.poseidon.browser.cache.CacheManager
import com.poseidon.browser.hermes.HermesEngine
import com.poseidon.browser.hermes.HermesMode
import com.poseidon.browser.hermes.translation.Languages
import com.poseidon.browser.security.SecretStore
import com.poseidon.browser.ui.components.RadioRow
import com.poseidon.browser.ui.components.SectionTitle
import com.poseidon.browser.ui.components.SettingRow
import com.poseidon.browser.ui.components.SwitchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Note(text: String) = Text(
    text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
)

/** Paramètres Hermès : activation, mode, langues, moteur (hors ligne / en ligne), modèles, glossaire, cache. */
@Composable
fun HermesSettings(container: AppContainer) {
    val s = container.browser.settings
    val repo = container.settings
    val hermes = container.hermes
    val scope = rememberCoroutineScope()

    Note("Hermès traduit les bulles des pages ouvertes dans le lecteur plein écran. La reconnaissance du texte (OCR) se fait toujours sur l'appareil. L'image d'origine n'est jamais modifiée : la traduction est un calque que l'on peut masquer à tout moment.")
    SwitchRow("Activer Hermès", "Désactivé : aucune analyse, modèles libérés de la mémoire", s.hermesEnabled) { scope.launch { repo.setHermesEnabled(it) } }

    SectionTitle("Mode")
    HermesMode.entries.forEach { m -> RadioRow(m.label, s.hermesMode == m, m.help) { scope.launch { repo.setHermesMode(m) } } }

    SectionTitle("Langue de traduction")
    var showAllTargets by remember { mutableStateOf(false) }
    val targets = if (showAllTargets) Languages.names.keys.toList() else listOf("fr", "en", "es", "de", "it", "pt")
    targets.forEach { code -> RadioRow(Languages.name(code), s.hermesTarget == code) { scope.launch { repo.setHermesTarget(code) } } }
    if (!showAllTargets) SettingRow("Autres langues…", onClick = { showAllTargets = true })

    SectionTitle("Langue d'origine")
    Note("« Automatique » essaie les modèles d'OCR sur la première page puis garde l'écriture reconnue pour la suite du chapitre.")
    listOf("auto" to "Automatique", "ja" to "Japonais", "ko" to "Coréen", "zh" to "Chinois", "en" to "Anglais").forEach { (code, label) ->
        RadioRow(label, s.hermesSource == code) { scope.launch { repo.setHermesSource(code) } }
    }

    SectionTitle("Moteur de traduction")
    HermesEngine.entries.forEach { e ->
        RadioRow(e.label, s.hermesEngine == e, when (e) {
            HermesEngine.OFFLINE -> "Fonctionne sans réseau avec les modèles installés ci-dessous"
            HermesEngine.DEEPL -> "Traduction plus naturelle ; seul le texte reconnu est envoyé à DeepL"
            HermesEngine.OPENAI -> "Traduction contextuelle (pages précédentes + glossaire) ; seul le texte est envoyé"
        }) { scope.launch { repo.setHermesEngine(e) } }
    }
    Note("Mode en ligne : seul le texte reconnu est transmis au service choisi, avec votre propre clé. Aucune image n'est jamais envoyée. Sans réseau, Hermès repasse automatiquement en traduction hors ligne si les modèles sont installés.")
    if (s.hermesEngine == HermesEngine.DEEPL) KeyField(container, SecretStore.DEEPL, "Clé API DeepL", "Les clés gratuites se terminent par « :fx »")
    if (s.hermesEngine == HermesEngine.OPENAI) {
        var url by remember(s.hermesOpenAiUrl) { mutableStateOf(s.hermesOpenAiUrl) }
        var model by remember(s.hermesOpenAiModel) { mutableStateOf(s.hermesOpenAiModel) }
        OutlinedTextField(url, { url = it }, label = { Text("Adresse de l'API (…/v1)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
        OutlinedTextField(model, { model = it }, label = { Text("Modèle") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
        Row(Modifier.padding(horizontal = 16.dp)) {
            OutlinedButton(enabled = url.startsWith("https://") || url.startsWith("http://"), onClick = {
                scope.launch { repo.setHermesOpenAi(url.trim(), model.trim()); container.browser.message("Service enregistré") }
            }) { Text("Enregistrer l'adresse et le modèle") }
        }
        KeyField(container, SecretStore.OPENAI, "Clé API du service", "Chiffrée sur l'appareil (Android Keystore)")
    }

    SectionTitle("Modèles hors ligne")
    Note("Reconnaissance du texte : modèles latin, japonais, coréen et chinois inclus dans l'application (aucun téléchargement). Traduction : un modèle par langue, à télécharger une fois ; l'anglais est intégré.")
    SwitchRow("Télécharger uniquement en Wi-Fi", null, s.hermesWifiOnlyModels) { scope.launch { repo.setHermesWifiOnlyModels(it) } }
    ModelManager(container)

    SectionTitle("Bulles")
    SwitchRow("Traduire aussi le texte hors des bulles", "Cartouches, panneaux ; les onomatopées dessinées restent ignorées", s.hermesOutsideBubbles) {
        scope.launch { repo.setHermesOutsideBubbles(it) }
    }

    SectionTitle("Ressources")
    Note(if (hermes.lowRam) "Appareil à mémoire limitée : au plus 1 page préparée à l'avance, analyse à résolution réduite." else "Pages suivantes préparées à l'avance en mode Automatique.")
    listOf(0 to "Aucune (page affichée seulement)", 1 to "1 page", 2 to "2 pages (recommandé)").forEach { (n, label) ->
        RadioRow(label, s.hermesPreload == n) { scope.launch { repo.setHermesPreload(n) } }
    }
    var size by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(Unit) { size = withContext(Dispatchers.IO) { hermes.cacheBytes() } }
    SettingRow("Cache des traductions", if (size < 0) "Calcul…" else "${CacheManager.format(size)} utilisés · maximum ${s.hermesCacheMaxMb} Mo")
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(32, 64, 128, 256).forEach { mb ->
            TextButton(onClick = { scope.launch { repo.setHermesCacheMax(mb); withContext(Dispatchers.IO) { hermes.trimDisk() }; size = withContext(Dispatchers.IO) { hermes.cacheBytes() } } }) {
                Text(if (s.hermesCacheMaxMb == mb) "[$mb Mo]" else "$mb Mo")
            }
        }
    }
    SettingRow("Vider le cache des traductions", onClick = {
        scope.launch { withContext(Dispatchers.IO) { hermes.clearCache() }; size = 0; container.browser.message("Cache Hermès vidé") }
    })
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun KeyField(container: AppContainer, name: String, label: String, help: String) {
    val secrets = container.hermes.secrets
    val scope = rememberCoroutineScope()
    var masked by remember { mutableStateOf(secrets.masked(name)) }
    var value by remember { mutableStateOf("") }
    SettingRow(label, masked?.let { "Enregistrée : $it" } ?: "Aucune clé enregistrée")
    OutlinedTextField(value, { value = it }, label = { Text("Nouvelle clé") }, supportingText = { Text(help) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = value.isNotBlank(), onClick = {
            scope.launch {
                withContext(Dispatchers.IO) { secrets.put(name, value) }
                value = ""; masked = secrets.masked(name)
                container.browser.message("Clé enregistrée (chiffrée)")
            }
        }) { Text("Enregistrer") }
        if (masked != null) TextButton(onClick = { secrets.remove(name); masked = null }) { Text("Supprimer la clé") }
    }
}

/** Liste, téléchargement et suppression des modèles de traduction ML Kit, avec leur taille sur l'appareil. */
@Composable
private fun ModelManager(container: AppContainer) {
    val hermes = container.hermes
    val s = container.browser.settings
    val scope = rememberCoroutineScope()
    val downloaded = remember { mutableStateListOf<String>() }
    val busy = remember { mutableStateListOf<String>() }
    var sizes by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var refresh by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(refresh) {
        try {
            val d = hermes.offline.downloaded()
            downloaded.clear(); downloaded.addAll(d)
            sizes = withContext(Dispatchers.IO) { hermes.modelSizes() }
            error = null
        } catch (e: Exception) {
            error = "Liste des modèles indisponible : ${e.message ?: e.javaClass.simpleName}"
        }
    }
    error?.let { Note(it) }
    val all = TranslateLanguage.getAllLanguages().sortedWith(compareBy({ it !in Languages.names }, { Languages.name(it) }))
    var showAll by remember { mutableStateOf(false) }
    val shown = if (showAll) all else all.filter { it in Languages.names || it in downloaded }
    sizes["_total"]?.let { Note("Espace occupé par les modèles de traduction : ${CacheManager.format(it)}") }
    shown.forEach { lang ->
        val has = lang in downloaded
        val sub = when {
            lang == TranslateLanguage.ENGLISH -> "Intégré"
            lang in busy -> "Téléchargement…"
            has -> "Installé" + (sizes[lang]?.let { " · " + CacheManager.format(it) } ?: "")
            else -> "Non installé"
        }
        SettingRow(Languages.name(lang), sub, trailing = {
            when {
                lang == TranslateLanguage.ENGLISH -> {}
                lang in busy -> CircularProgressIndicator(Modifier.width(24.dp).height(24.dp), strokeWidth = 2.dp)
                has -> TextButton(onClick = { scope.launch { runCatching { hermes.offline.delete(lang) }; refresh++ } }) { Text("Supprimer") }
                else -> TextButton(onClick = {
                    busy += lang
                    scope.launch {
                        try {
                            hermes.offline.download(lang, s.hermesWifiOnlyModels)
                            container.browser.message("Modèle ${Languages.name(lang)} installé")
                        } catch (e: Exception) {
                            container.browser.message("Téléchargement impossible : ${e.message ?: e.javaClass.simpleName}" +
                                if (s.hermesWifiOnlyModels) " (Wi-Fi requis)" else "")
                        } finally {
                            busy -= lang; refresh++
                        }
                    }
                }) { Text("Télécharger") }
            }
        })
    }
    if (!showAll) SettingRow("Afficher toutes les langues (${all.size})", onClick = { showAll = true })
}
