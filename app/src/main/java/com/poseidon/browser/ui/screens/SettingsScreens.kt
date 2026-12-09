package com.poseidon.browser.ui.screens

import com.poseidon.browser.reader.FitMode
import com.poseidon.browser.reader.ReaderMode
import com.poseidon.browser.reader.ReadingDirection
import androidx.compose.material.icons.filled.AutoStories

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.poseidon.browser.AppContainer
import com.poseidon.browser.BuildConfig
import com.poseidon.browser.adblock.BlockModule
import com.poseidon.browser.browser.SearchEngine
import com.poseidon.browser.cache.CacheManager
import com.poseidon.browser.data.ArianeEntity
import com.poseidon.browser.data.LockMethod
import com.poseidon.browser.data.ThemeMode
import com.poseidon.browser.security.LockPolicy
import com.poseidon.browser.ui.components.PanelScaffold
import com.poseidon.browser.ui.components.RadioRow
import com.poseidon.browser.ui.components.SectionTitle
import com.poseidon.browser.ui.components.SettingRow
import com.poseidon.browser.ui.components.SwitchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

enum class SettingsPage(val title: String) {
    GENERAL("Général"), ADBLOCK("Bloqueur de publicités"), SECURITY("Protection par verrouillage"),
    ARIANE("Ariane"), READER("Lecteur d'images"), HERMES("Hermès (traduction)"), TABS("Onglets et mémoire"), DATA("Cache et données"), DEVELOPER("Développeur"), ABOUT("À propos")
}

@Composable
fun SettingsPanel(container: AppContainer, activity: FragmentActivity, start: SettingsPage?, onOpenDiagnostic: () -> Unit = {}, onClose: () -> Unit) {
    var page by remember { mutableStateOf(start) }
    val current = page
    if (current == null) {
        PanelScaffold("Paramètres", onClose) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SettingRow("Général", "Thème, moteur de recherche, page d'accueil", Icons.Default.Palette, onClick = { page = SettingsPage.GENERAL })
                SettingRow("Bloqueur de publicités", "Modules, statistiques, listes, liste blanche", Icons.Default.Shield, onClick = { page = SettingsPage.ADBLOCK })
                SettingRow("Protection par verrouillage", "Code PIN, mot de passe, empreinte", Icons.Default.Lock, onClick = { page = SettingsPage.SECURITY })
                SettingRow("Ariane", "Retour au sommaire, bouton flottant", Icons.AutoMirrored.Filled.MenuBook, onClick = { page = SettingsPage.ARIANE })
                SettingRow("Lecteur d'images", "Mode de lecture, sens, ajustement, préchargement", Icons.Default.AutoStories, onClick = { page = SettingsPage.READER })
                SettingRow("Hermès (traduction)", "Traduction des bulles, modèles hors ligne, service en ligne", Icons.Default.Translate, onClick = { page = SettingsPage.HERMES })
                SettingRow("Onglets et mémoire", "Session, mise en veille des onglets", Icons.Default.Memory, onClick = { page = SettingsPage.TABS })
                SettingRow("Cache et données", "Taille du cache, effacement", Icons.Default.Storage, onClick = { page = SettingsPage.DATA })
                SettingRow("Développeur", "Diagnostic d'affichage, isolation des modules", Icons.Default.Build, onClick = { page = SettingsPage.DEVELOPER })
                SettingRow("À propos", "Version, licences, limites connues", Icons.Default.Info, onClick = { page = SettingsPage.ABOUT })
            }
        }
    } else {
        val back = { if (start != null && current == start) onClose() else page = null }
        BackHandler { back() }
        PanelScaffold(current.title, back) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                when (current) {
                    SettingsPage.GENERAL -> GeneralSettings(container)
                    SettingsPage.ADBLOCK -> AdBlockSettings(container)
                    SettingsPage.SECURITY -> SecuritySettings(container, activity)
                    SettingsPage.ARIANE -> ArianeSettings(container)
                    SettingsPage.READER -> ReaderSettings(container)
                    SettingsPage.HERMES -> HermesSettings(container)
                    SettingsPage.TABS -> TabSettings(container)
                    SettingsPage.DATA -> DataSettings(container)
                    SettingsPage.DEVELOPER -> DeveloperSettings(container, onOpenDiagnostic)
                    SettingsPage.ABOUT -> AboutSettings(container)
                }
            }
        }
    }
}

@Composable
private fun GeneralSettings(container: AppContainer) {
    val s = container.browser.settings
    val repo = container.settings
    val scope = rememberCoroutineScope()
    var home by remember { mutableStateOf(s.homePage) }
    SectionTitle("Thème")
    ThemeMode.entries.forEach { m -> RadioRow(m.label, s.theme == m) { scope.launch { repo.setTheme(m) } } }
    SectionTitle("Moteur de recherche")
    SearchEngine.entries.forEach { e -> RadioRow(e.label, s.searchEngine == e) { scope.launch { repo.setSearchEngine(e) } } }
    SectionTitle("Page d'accueil")
    Text("Laissez vide pour la page d'accueil Poséidon.", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(home, { home = it }, singleLine = true, label = { Text("https://…") }, modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        TextButton(onClick = {
            val v = home.trim()
            val ok = v.isEmpty() || v.startsWith("http://") || v.startsWith("https://")
            if (ok) scope.launch { repo.setHomePage(v); container.browser.message("Page d'accueil enregistrée") }
            else container.browser.message("L'adresse doit commencer par https://")
        }) { Text("OK") }
    }
    SectionTitle("Affichage")
    SwitchRow("Garder l'écran allumé", "Pratique pendant la lecture (consomme plus de batterie)", s.keepScreenOn) { scope.launch { repo.setKeepScreenOn(it) } }
    SectionTitle("Version pour ordinateur")
    SwitchRow("Version pour ordinateur par défaut", "Appliquée aux sites sans choix mémorisé. Le menu de chaque onglet permet de la changer pour le site affiché (choix mémorisé par site, sauf en navigation privée).", s.desktopDefault) {
        scope.launch { repo.setDesktopDefault(it) }
    }
    val remembered = s.desktopHosts.size + s.mobileHosts.size
    SettingRow(
        "Sites mémorisés : $remembered",
        if (remembered == 0) "Aucun choix mémorisé" else "Ordinateur : ${s.desktopHosts.sorted().joinToString().ifEmpty { "—" }}\nMobile : ${s.mobileHosts.sorted().joinToString().ifEmpty { "—" }}",
        onClick = if (remembered > 0) ({ scope.launch { repo.clearDesktopSites(); container.browser.message("Choix par site oubliés") } }) else null
    )
    if (remembered > 0) Text("Appuyez sur la ligne ci-dessus pour oublier ces choix.", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
}

@Composable
private fun AdBlockSettings(container: AppContainer) {
    val s = container.browser.settings
    val repo = container.settings
    val ab = container.adBlock
    val scope = rememberCoroutineScope()
    val total by container.db.blockStats().total().collectAsState(initial = 0L)
    val byModule by container.db.blockStats().byModule().collectAsState(initial = emptyList())
    val topHosts by container.db.blockStats().topHosts(15).collectAsState(initial = emptyList())
    val sites by container.db.siteConfig().all().collectAsState(initial = emptyList())
    val info by ab.listInfo.collectAsState()
    val updating by ab.updating.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var confirmReset by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(15_000) } }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }

    SectionTitle("Modules (indépendants)")
    BlockModule.entries.forEach { m ->
        val enabled = s.modulesEnabled[m] ?: true
        val pausedUntil = s.modulesPausedUntil[m] ?: 0L
        val paused = enabled && pausedUntil > now
        var menu by remember { mutableStateOf(false) }
        val count = byModule.firstOrNull { it.module == m.key }?.total ?: 0
        SettingRow(
            m.label,
            (if (paused) "En pause jusqu'à ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(pausedUntil))} · " else "") +
                "$count bloqués\n${m.description}",
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (enabled) {
                        TextButton(onClick = { menu = true }) { Text(if (paused) "Reprendre" else "Pause") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (paused) DropdownMenuItem(text = { Text("Reprendre maintenant") }, onClick = { menu = false; scope.launch { repo.pauseModule(m, 0) } })
                            listOf(15 to "15 minutes", 60 to "1 heure", 24 * 60 to "24 heures").forEach { (min, label) ->
                                DropdownMenuItem(text = { Text("Pause $label") }, onClick = {
                                    menu = false; scope.launch { repo.pauseModule(m, System.currentTimeMillis() + min * 60_000L) }
                                })
                            }
                        }
                    }
                    Switch(checked = enabled, onCheckedChange = { scope.launch { repo.setModuleEnabled(m, it) } })
                }
            }
        )
    }
    Text("Les changements s'appliquent au prochain chargement de page.", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))

    SectionTitle("Statistiques")
    SettingRow("Total bloqué", "$total éléments depuis l'installation")
    if (topHosts.isNotEmpty()) {
        Text("Sites les plus protégés", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        topHosts.forEach { h ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
                Text(h.host, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Text(h.total.toString(), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    TextButton(onClick = { confirmReset = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Remettre les statistiques à zéro") }

    SectionTitle("Listes de filtrage")
    SettingRow(
        "Règles chargées",
        "Publicités : ${info.adsRules} · Traqueurs : ${info.trackerRules} · Scripts : ${info.scriptRules}\n" +
            (if (s.filterLastUpdate > 0) "Mises à jour le ${fmt.format(Date(s.filterLastUpdate))}" else "Listes intégrées à l'application")
    )
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            scope.launch {
                ab.updateLists().onSuccess { container.browser.message(it) }
                    .onFailure { container.browser.message("Échec de la mise à jour : ${it.message ?: "réseau indisponible"}") }
            }
        }, enabled = !updating) { Text(if (updating) "Mise à jour…" else "Mettre à jour") }
        if (s.filterLastUpdate > 0) OutlinedButton(onClick = { scope.launch { ab.resetToBundled() } }) { Text("Listes intégrées") }
    }
    SwitchRow("Mise à jour automatique", "Une fois par semaine, au démarrage (EasyList, EasyPrivacy, Peter Lowe)", s.autoUpdateFilters) {
        scope.launch { repo.setAutoUpdateFilters(it) }
    }

    SectionTitle("Liste blanche et réglages par site")
    if (sites.isEmpty()) Text("Aucun site personnalisé. Utilisez l'icône bouclier dans la barre d'adresse.", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
    sites.forEach { c ->
        val desc = if (c.whitelisted) "Liste blanche (aucun blocage)" else
            "Désactivés : " + c.disabledSet().mapNotNull { BlockModule.fromKey(it)?.label }.joinToString(", ")
        SettingRow(c.host, desc, trailing = {
            IconButton(onClick = { scope.launch { container.db.siteConfig().delete(c) } }) { Icon(Icons.Default.Delete, "Retirer") }
        })
    }
    if (confirmReset) ConfirmDialog("Remettre les statistiques à zéro ?", onConfirm = { scope.launch { container.db.blockStats().clear() } }) { confirmReset = false }
}

@Composable
private fun SecuritySettings(container: AppContainer, activity: FragmentActivity) {
    val s = container.browser.settings
    val repo = container.settings
    val creds = container.credentials
    val scope = rememberCoroutineScope()
    var setup by remember { mutableStateOf<LockMethod?>(null) }
    var askDisable by remember { mutableStateOf(false) }
    val bioAvailable = remember { biometricAvailable(activity) }
    val enabled = s.lockEnabled && creds.hasCredential()

    SwitchRow("Verrouiller Poséidon", if (enabled) "Activé · ${s.lockMethod.label}" else "Désactivé", enabled, icon = Icons.Default.Lock) { on ->
        if (on) setup = LockMethod.PIN else askDisable = true
    }
    if (enabled) {
        SectionTitle("Méthode")
        LockMethod.entries.forEach { m -> RadioRow(m.label, s.lockMethod == m, "Changer → nouvelle saisie") { setup = m } }
        SwitchRow(
            "Empreinte digitale",
            if (bioAvailable) "Déverrouiller avec l'empreinte (le code reste disponible en secours)" else "Aucune empreinte enregistrée ou capteur indisponible",
            s.lockBiometric && bioAvailable, enabled = bioAvailable
        ) { on ->
            if (on) showBiometricPrompt(activity, "Confirmer l'empreinte", onSuccess = { scope.launch { repo.setLockBiometric(true) } })
            else scope.launch { repo.setLockBiometric(false) }
        }
        SectionTitle("Quand verrouiller")
        Text("Toujours : extinction de l'écran, verrouillage du téléphone, redémarrage et fermeture complète de l'application.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
        SwitchRow("Au passage en arrière-plan", "Quand vous changez d'application", s.lockOnBackground) { scope.launch { repo.setLockOnBackground(it) } }
        if (s.lockOnBackground) {
            SectionTitle("Délai en arrière-plan")
            LockPolicy.DELAY_CHOICES.forEach { (sec, label) -> RadioRow(label, s.lockDelaySec == sec) { scope.launch { repo.setLockDelay(sec) } } }
        }
        Text("L'aperçu de Poséidon est masqué dans les applications récentes tant que la protection est active.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
    }

    setup?.let { method ->
        CredentialDialog(method, onDismiss = { setup = null }) { secret ->
            scope.launch {
                withContext(Dispatchers.Default) { creds.save(secret) }
                repo.setLock(true, method)
                container.browser.message("Verrouillage activé (${method.label})")
            }
            setup = null
        }
    }
    if (askDisable) {
        VerifyDialog(container, s.lockMethod, onDismiss = { askDisable = false }) {
            scope.launch {
                repo.setLock(false, s.lockMethod)
                creds.clear()
                container.browser.message("Verrouillage désactivé")
            }
            askDisable = false
        }
    }
}

@Composable
private fun CredentialDialog(method: LockMethod, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val isPin = method == LockMethod.PIN
    val valid = if (isPin) LockPolicy.isValidPin(first) else LockPolicy.isValidPassword(first)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isPin) "Choisir un code PIN" else "Choisir un mot de passe") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (isPin) "4 à 12 chiffres" else "6 caractères minimum", style = MaterialTheme.typography.bodySmall)
                val kb = KeyboardOptions(keyboardType = if (isPin) KeyboardType.NumberPassword else KeyboardType.Password)
                OutlinedTextField(first, { v -> first = if (isPin) v.filter { it.isDigit() }.take(12) else v }, singleLine = true,
                    label = { Text("Nouveau") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb)
                OutlinedTextField(second, { v -> second = if (isPin) v.filter { it.isDigit() }.take(12) else v }, singleLine = true,
                    label = { Text("Confirmer") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb,
                    isError = second.isNotEmpty() && second != first)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(first) }, enabled = valid && first == second) { Text("Enregistrer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

@Composable
private fun VerifyDialog(container: AppContainer, method: LockMethod, onDismiss: () -> Unit, onOk: () -> Unit) {
    var secret by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Confirmer avec le code actuel") },
        text = {
            OutlinedTextField(secret, { secret = it; error = false }, singleLine = true, isError = error,
                label = { Text(if (error) "Code incorrect" else method.label) }, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = if (method == LockMethod.PIN) KeyboardType.NumberPassword else KeyboardType.Password))
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    if (container.lock.lockoutRemaining() > 0) { error = true; return@launch }
                    val ok = withContext(Dispatchers.Default) { container.credentials.verify(secret) }
                    if (ok) onOk() else error = true
                }
            }) { Text("Valider") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

@Composable
private fun ArianeSettings(container: AppContainer) {
    val s = container.browser.settings
    val repo = container.settings
    val scope = rememberCoroutineScope()
    val entries by container.ariane.entries.collectAsState(initial = emptyList())
    var size by remember { mutableFloatStateOf(s.arianeSizeDp.toFloat()) }
    var alpha by remember { mutableFloatStateOf(s.arianeAlpha) }
    var editing by remember { mutableStateOf<ArianeEntity?>(null) }

    SwitchRow("Activer Ariane", "Retour direct à la page principale d'un manga", s.arianeEnabled) { scope.launch { repo.setArianeEnabled(it) } }
    SwitchRow("Détection automatique", "Reconnaît les pages de chapitres et les sommaires (adresse, liste de chapitres)", s.arianeAutoDetect, enabled = s.arianeEnabled) {
        scope.launch { repo.setArianeAutoDetect(it) }
    }
    SwitchRow("Bouton flottant", "Appui : retour au sommaire · Appui long : réglages rapides · Glisser : déplacer", s.arianeButton, enabled = s.arianeEnabled) {
        scope.launch { repo.setArianeButton(it) }
    }
    SectionTitle("Apparence du bouton")
    Text("Taille : ${size.toInt()} dp", Modifier.padding(horizontal = 16.dp))
    Slider(size, { size = it }, valueRange = 36f..80f, modifier = Modifier.padding(horizontal = 16.dp),
        onValueChangeFinished = { scope.launch { repo.setArianeSize(size.toInt()) } })
    Text("Opacité : ${(alpha * 100).toInt()} %", Modifier.padding(horizontal = 16.dp))
    Slider(alpha, { alpha = it }, valueRange = 0.25f..1f, modifier = Modifier.padding(horizontal = 16.dp),
        onValueChangeFinished = { scope.launch { repo.setArianeAlpha(alpha) } })
    TextButton(onClick = { scope.launch { repo.setArianePosition(1f, 0.7f) } }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Replacer le bouton") }

    SectionTitle("Sommaires mémorisés (${entries.size})")
    if (entries.isEmpty()) Text("Aucun sommaire pour l'instant.", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
    entries.forEach { e ->
        SettingRow(e.title, "${e.summaryUrl}\n${if (e.manual) "Manuel" else "Automatique"} · ${e.host}${if (e.seriesSlug.isEmpty()) " (tout le site)" else ""}", trailing = {
            Row {
                IconButton(onClick = { editing = e }) { Icon(Icons.Default.Edit, "Modifier") }
                IconButton(onClick = { container.ariane.delete(e.id) }) { Icon(Icons.Default.Close, "Supprimer") }
            }
        })
    }
    editing?.let { e ->
        var url by remember(e.id) { mutableStateOf(e.summaryUrl) }
        var title by remember(e.id) { mutableStateOf(e.title) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Modifier le sommaire") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Titre") }, singleLine = true)
                    OutlinedTextField(url, { url = it }, label = { Text("Adresse") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = { container.ariane.edit(e.id, url.trim(), title.ifBlank { url }); editing = null },
                    enabled = url.trim().startsWith("http")) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Annuler") } }
        )
    }
}

@Composable
private fun ReaderSettings(container: AppContainer) {
    val s = container.browser.settings
    val repo = container.settings
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    Text("Ouvrez le lecteur par un appui long sur une image (« Lire en plein écran ») ou par Menu → Mode lecture.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    SectionTitle("Mode de lecture")
    ReaderMode.entries.forEach { m ->
        RadioRow(m.label, s.readerMode == m, if (m == ReaderMode.AUTO) "Défilement continu si les images sont de longues bandes verticales" else null) {
            scope.launch { repo.setReaderMode(m) }
        }
    }
    SectionTitle("Sens de lecture (mode pages)")
    ReadingDirection.entries.forEach { d -> RadioRow(d.label, s.readerDirection == d) { scope.launch { repo.setReaderDirection(d) } } }
    SectionTitle("Ajustement des pages")
    FitMode.entries.forEach { f ->
        RadioRow(f.label, s.readerFit == f, if (f == FitMode.AUTO) "Largeur pour les images très hautes, sinon page entière" else null) {
            scope.launch { repo.setReaderFit(f) }
        }
    }
    SwitchRow("Zones de toucher", "Bords gauche/droit : page précédente/suivante · centre : panneau", s.readerTapZones) { scope.launch { repo.setReaderTapZones(it) } }
    SectionTitle("Préchargement")
    Text("Nombre d'images suivantes téléchargées à l'avance (davantage = plus de données et de mémoire).",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
    listOf(0 to "Aucune", 1 to "1", 2 to "2 (recommandé)", 4 to "4").forEach { (n, label) ->
        RadioRow(label, s.readerPreload == n) { scope.launch { repo.setReaderPreload(n) } }
    }
    SectionTitle("Position de lecture")
    SwitchRow("Mémoriser la position par chapitre", "Jamais pour les onglets privés", s.readerRememberPosition) { scope.launch { repo.setReaderRememberPosition(it) } }
    SettingRow("Effacer les positions mémorisées", onClick = { confirm = true })
    if (confirm) {
        ConfirmDialog("Effacer toutes les positions de lecture ?", onConfirm = {
            scope.launch { container.db.readerPositions().clear(); container.browser.message("Positions effacées") }
        }) { confirm = false }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun TabSettings(container: AppContainer) {
    val s = container.browser.settings
    val repo = container.settings
    val scope = rememberCoroutineScope()
    SwitchRow("Restaurer la session", "Rouvre vos onglets normaux au lancement (jamais les onglets privés)", s.restoreSession) {
        scope.launch { repo.setRestoreSession(it); if (!it) container.db.tabSession().clear() }
    }
    SectionTitle("Onglets gardés actifs en mémoire")
    Text("Au-delà, les onglets les moins récents sont mis en veille (page déchargée, adresse et position conservées). Les onglets inactifs depuis 10 minutes sont aussi mis en veille.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
    listOf(1 to "1 (économie maximale)", 2 to "2", 3 to "3 (recommandé)", 5 to "5", 8 to "8 (téléphone puissant)").forEach { (n, label) ->
        RadioRow(label, s.maxLiveTabs == n) { scope.launch { repo.setMaxLiveTabs(n) } }
    }
}

@Composable
private fun DataSettings(container: AppContainer) {
    val s = container.browser.settings
    val repo = container.settings
    val scope = rememberCoroutineScope()
    var size by remember { mutableLongStateOf(-1L) }
    var confirm by remember { mutableStateOf<String?>(null) }
    suspend fun refresh() { size = container.cache.cacheSizeBytes() }
    LaunchedEffect(Unit) { refresh() }

    SectionTitle("Cache")
    SettingRow("Taille actuelle", if (size < 0) "Calcul…" else CacheManager.format(size))
    Button(onClick = { scope.launch { container.cache.clearCache(container.tabs.current?.webView); refresh(); container.browser.message("Cache vidé") } },
        modifier = Modifier.padding(horizontal = 16.dp)) { Text("Vider le cache") }
    SectionTitle("Taille maximale du cache")
    Text("Si cette taille est dépassée, le cache est vidé automatiquement quand Poséidon passe en arrière-plan.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
    listOf(64, 128, 256, 512, 1024).forEach { mb ->
        RadioRow(if (mb >= 1024) "1 Go" else "$mb Mo", s.cacheMaxMb == mb) { scope.launch { repo.setCacheMax(mb) } }
    }
    SectionTitle("Données de navigation")
    SettingRow("Effacer l'historique", onClick = { confirm = "history" })
    SettingRow("Effacer cookies et données de sites", "Vous serez déconnecté des sites", onClick = { confirm = "cookies" })
    SettingRow("Effacer les sommaires Ariane", onClick = { confirm = "ariane" })
    confirm?.let { what ->
        ConfirmDialog("Confirmer l'effacement ?", onConfirm = {
            scope.launch {
                when (what) {
                    "history" -> container.db.history().clear()
                    "cookies" -> container.cache.clearCookiesAndStorage()
                    "ariane" -> container.ariane.clearAll()
                }
                container.browser.message("Données effacées")
            }
        }) { confirm = null }
    }
}

@Composable
private fun DeveloperSettings(container: AppContainer, onOpenDiagnostic: () -> Unit) {
    val s = container.browser.settings
    val scope = rememberCoroutineScope()
    SwitchRow("Mode développeur", "Ajoute « Diagnostic d'affichage » au menu. Sert à comprendre pourquoi une page s'affiche autrement que dans Chrome.",
        checked = s.developerMode) { v -> scope.launch { container.settings.setDeveloperMode(v) } }
    SettingRow("Diagnostic de l'onglet actuel", "Mesures des images et du viewport, réglages WebView, injections, requêtes bloquées, bascules d'isolation",
        Icons.Default.Build, enabled = container.tabs.current?.webView != null, onClick = onOpenDiagnostic)
    Text(
        "Le diagnostic lit la page sans la modifier. Les bascules d'isolation ne concernent que l'onglet actuel, " +
            "sont temporaires (jamais enregistrées) et rechargent la page pour comparer.",
        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
private fun AboutSettings(container: AppContainer) {
    SettingRow("Poséidon ${BuildConfig.VERSION_NAME}", "Navigateur Android optimisé pour la lecture de mangas")
    SettingRow("Isolation des onglets privés", if (container.browser.privateIsolation) "Prise en charge (profil WebView séparé)" else "Non prise en charge par la WebView de ce téléphone")
    SectionTitle("Listes de filtrage")
    Text("EasyList et EasyPrivacy (© EasyList authors, GPLv3 / CC BY-SA 3.0, easylist.to) ; liste de serveurs publicitaires de Peter Lowe (pgl.yoyo.org).",
        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
    SectionTitle("Limites de cette version")
    Text(
        "• La traduction Hermès arrivera dans une prochaine version.\n" +
            "• Lecteur : les images dessinées dans un <canvas> ou chargées en blob: ne sont pas extractibles (utilisez la capture de l'affichage).\n" +
            "• Les téléchargements de type blob: ou data: ne sont pas pris en charge.\n" +
            "• Caméra, micro et géolocalisation sont refusés aux sites.\n" +
            "• Le blocage se fait par listes de domaines et règles de scripts ; les règles cosmétiques d'EasyList ne sont pas appliquées.",
        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp)
    )
    Spacer(Modifier.height(8.dp))
}
