package com.poseidon.browser.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.poseidon.browser.AppContainer
import com.poseidon.browser.R
import com.poseidon.browser.adblock.BlockModule
import com.poseidon.browser.adblock.DomainUtils
import com.poseidon.browser.browser.UrlInput
import com.poseidon.browser.data.SiteConfigEntity
import com.poseidon.browser.tabs.BrowserTab
import kotlinx.coroutines.launch

@Composable
fun AddressBar(
    tab: BrowserTab?, editing: Boolean, query: TextFieldValue, modifier: Modifier,
    onStartEdit: () -> Unit, onQueryChange: (TextFieldValue) -> Unit, onSubmit: () -> Unit, onCancel: () -> Unit,
    onShield: () -> Unit, onReload: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!editing) {
                IconButton(onClick = onShield) {
                    val n = tab?.blockedOnPage ?: 0
                    BadgedBox(badge = { if (n > 0) Badge { Text(if (n > 999) "999+" else n.toString()) } }) {
                        Icon(Icons.Default.Shield, "Protection du site", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            val shape = RoundedCornerShape(50)
            Row(
                Modifier.weight(1f).height(42.dp).background(MaterialTheme.colorScheme.surface, shape)
                    .clickable(enabled = !editing, onClick = onStartEdit).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (tab?.isPrivate == true) {
                    Icon(Icons.Default.VisibilityOff, "Onglet privé", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(8.dp))
                } else if (tab != null && tab.url.startsWith("https://") && !tab.showHome) {
                    Icon(Icons.Default.Lock, "Connexion sécurisée", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                }
                if (editing) {
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { focus.requestFocus() }
                    BasicTextField(
                        value = query, onValueChange = onQueryChange, singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                        keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                        modifier = Modifier.weight(1f).focusRequester(focus),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (query.text.isEmpty()) Text("Rechercher ou saisir une adresse", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                inner()
                            }
                        }
                    )
                } else {
                    val text = when {
                        tab == null || tab.showHome || tab.url.isBlank() -> "Rechercher ou saisir une adresse"
                        else -> UrlInput.display(tab.url)
                    }
                    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                        color = if (tab == null || tab.showHome || tab.url.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                }
            }
            if (editing) {
                IconButton(onClick = onCancel) { Icon(Icons.Default.Close, "Annuler") }
            } else {
                IconButton(onClick = onReload, enabled = tab != null && !tab.showHome) {
                    Icon(if (tab?.isLoading == true) Icons.Default.Close else Icons.Default.Refresh, if (tab?.isLoading == true) "Arrêter" else "Actualiser")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(container: AppContainer, tab: BrowserTab, onOpen: (String) -> Unit, onSearch: () -> Unit) {
    val bookmarks by container.db.bookmarks().all().collectAsState(initial = emptyList())
    val total by container.db.blockStats().total().collectAsState(initial = 0L)
    val browser = container.browser
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(32.dp))
            Box(Modifier.size(96.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_trident), null, Modifier.size(88.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text("Poséidon", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            if (tab.isPrivate) {
                Spacer(Modifier.height(16.dp))
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.VisibilityOff, null); Spacer(Modifier.width(8.dp))
                            Text("Navigation privée", fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (browser.privateIsolation)
                                "Aucun historique ni session enregistrés. Cookies, stockage et cache sont isolés des onglets normaux et effacés à la fermeture du dernier onglet privé."
                            else
                                "Aucun historique ni session enregistrés, cache désactivé. Votre version de WebView ne permet pas d'isoler les cookies : ils sont partagés avec les onglets normaux.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Row(
                Modifier.fillMaxWidth().height(52.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(50))
                    .clickable(onClick = onSearch).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text("Rechercher avec ${browser.settings.searchEngine.label}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (bookmarks.isNotEmpty()) {
                Spacer(Modifier.height(28.dp))
                Text("Favoris", style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    bookmarks.forHome().forEach { b ->
                        Column(Modifier.width(76.dp).clickable { onOpen(b.url) }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                                Text((DomainUtils.hostOf(b.url) ?: b.title).take(1).uppercase(), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(b.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Shield, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("$total éléments bloqués depuis l'installation", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MainMenu(container: AppContainer, tab: BrowserTab?, onPanel: (Panel) -> Unit, onReader: () -> Unit, onFit: () -> Unit, onShare: (String) -> Unit, onDismiss: () -> Unit,
             onOpenImages: () -> Unit = {}, onOpenFolder: () -> Unit = {}) {
    val browser = container.browser
    val tabs = container.tabs
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val url = tab?.url.orEmpty()
    val hasPage = tab != null && url.isNotBlank() && !tab.showHome
    val bookmarked by container.db.bookmarks().isBookmarked(url).collectAsState(initial = 0)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp)) {
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                MenuTile(Icons.Default.Add, "Nouvel onglet") { browser.newTab(false); onDismiss() }
                MenuTile(Icons.Default.VisibilityOff, "Onglet privé") { browser.newTab(true); onDismiss() }
                MenuTile(if (bookmarked > 0) Icons.Default.Star else Icons.Default.StarBorder, if (bookmarked > 0) "Favori ✓" else "Ajouter favori", enabled = hasPage) {
                    tab?.let { browser.toggleBookmark(it) }
                }
                MenuTile(Icons.Default.Fullscreen, "Plein écran") { browser.fullscreen = true; onDismiss() }
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()
            MenuRow(Icons.Default.AutoStories, "Mode lecture (images de la page)", enabled = hasPage && tab?.webView != null) { onReader() }
            MenuRow(Icons.Default.PhotoLibrary, "Ouvrir des images de l'appareil") { onOpenImages() }
            MenuRow(Icons.Default.FolderOpen, "Ouvrir un dossier d'images") { onOpenFolder() }
            MenuCheckRow(Icons.Default.FitScreen, "Ajuster l'image à l'écran", checked = tab?.fitMode != null, enabled = hasPage && tab?.webView != null) { onFit() }
            if (browser.settings.developerMode) {
                MenuRow(Icons.Default.Build, "Diagnostic d'affichage", enabled = tab?.webView != null) { onPanel(Panel.DIAGNOSTIC) }
            }
            MenuCheckRow(Icons.Default.Computer, "Version pour ordinateur", checked = tab?.desktop == true, enabled = hasPage && tab?.webView != null) {
                tab?.let { t -> browser.setDesktop(t, !t.desktop) }
                onDismiss()
            }
            MenuRow(Icons.Default.History, "Historique") { onPanel(Panel.HISTORY) }
            MenuRow(Icons.Default.Bookmarks, "Favoris") { onPanel(Panel.BOOKMARKS) }
            MenuRow(Icons.Default.Download, "Téléchargements") { onPanel(Panel.DOWNLOADS) }
            MenuRow(Icons.Default.Shield, "Protection de ce site", enabled = hasPage) { onPanel(Panel.SHIELD) }
            if (browser.settings.arianeEnabled) {
                MenuRow(Icons.AutoMirrored.Filled.MenuBook, "Ariane : définir cette page comme sommaire", enabled = hasPage) {
                    browser.arianeSetCurrentAsSummary(); onDismiss()
                }
            }
            MenuRow(Icons.Default.Restore, "Rouvrir l'onglet fermé", enabled = tabs.closedCount > 0) { tabs.reopenClosed(); onDismiss() }
            MenuRow(Icons.Default.Share, "Partager la page", enabled = hasPage) { onShare(url); onDismiss() }
            MenuRow(Icons.Default.Settings, "Paramètres") { onPanel(Panel.SETTINGS) }
        }
    }
}

@Composable
private fun MenuTile(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Column(Modifier.width(84.dp).clickable(enabled = enabled, onClick = onClick).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (enabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.outline)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2)
    }
}

@Composable
private fun MenuCheckRow(icon: ImageVector, label: String, checked: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
        Spacer(Modifier.width(18.dp))
        Text(label, Modifier.weight(1f), color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
        androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.width(8.dp))
    }
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
        Spacer(Modifier.width(18.dp))
        Text(label, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
    }
}

/** Panneau « Protection de ce site » : compteurs réels, liste blanche et modules par site. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShieldSheet(container: AppContainer, tab: BrowserTab?, onOpenSettings: () -> Unit, onDismiss: () -> Unit) {
    val host = DomainUtils.hostOf(tab?.url)
    val scope = rememberCoroutineScope()
    val configs by container.db.siteConfig().all().collectAsState(initial = emptyList())
    val cfg = configs.firstOrNull { it.host == host } ?: host?.let { SiteConfigEntity(it) }
    val siteStats by (host?.let { container.db.blockStats().forHost(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .collectAsState(initial = emptyList())
    val settings = container.browser.settings
    val now = System.currentTimeMillis()
    fun save(c: SiteConfigEntity) = scope.launch { container.adBlock.setSiteConfig(c) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text(host ?: "Aucun site", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
            Text("${tab?.blockedOnPage ?: 0} éléments bloqués sur cette page · ${siteStats.sumOf { it.total }} sur ce site au total",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp))
            if (host != null && cfg != null) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Protection active sur ce site", fontWeight = FontWeight.SemiBold)
                        Text(if (cfg.whitelisted) "Site en liste blanche : rien n'est bloqué" else "Désactivez pour mettre le site en liste blanche",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = !cfg.whitelisted, onCheckedChange = { save(cfg.copy(whitelisted = !it)) })
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                BlockModule.entries.forEach { m ->
                    val globalOn = settings.moduleActive(m, now)
                    val siteOn = m.key !in cfg.disabledSet()
                    val count = siteStats.firstOrNull { it.module == m.key }?.total ?: 0
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.label)
                            Text(
                                when {
                                    !globalOn -> "Désactivé globalement"
                                    else -> "$count bloqués sur ce site"
                                },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = siteOn && globalOn && !cfg.whitelisted,
                            enabled = globalOn && !cfg.whitelisted,
                            onCheckedChange = { on ->
                                val set = cfg.disabledSet().toMutableSet().apply { if (on) remove(m.key) else add(m.key) }
                                save(cfg.copy(disabledModules = set.joinToString(",")))
                            }
                        )
                    }
                }
                Text("Les changements s'appliquent au prochain chargement de la page.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { container.browser.reload(); onDismiss() }) { Text("Recharger") }
                    TextButton(onClick = onOpenSettings) { Text("Réglages du bloqueur") }
                }
            }
        }
    }
}

/** Réglages rapides d'Ariane (appui long sur le bouton flottant). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArianeQuickSheet(container: AppContainer, tab: BrowserTab?, onOpenSettings: () -> Unit, onDismiss: () -> Unit) {
    val s = container.browser.settings
    val scope = rememberCoroutineScope()
    var size by remember { mutableFloatStateOf(s.arianeSizeDp.toFloat()) }
    var alpha by remember { mutableFloatStateOf(s.arianeAlpha) }
    var editTarget by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text("Ariane", style = MaterialTheme.typography.titleLarge)
            val target = tab?.arianeTarget
            Text(
                if (target != null) "Sommaire : ${target.title}\n${target.url}\n(${target.source.label})" else "Aucun sommaire connu pour cette page.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { container.browser.arianeSetCurrentAsSummary(); onDismiss() }, enabled = tab != null && !tab.showHome) {
                    Text("Cette page = sommaire")
                }
                if (target != null) TextButton(onClick = { editTarget = true }) { Text("Modifier") }
            }
            Spacer(Modifier.height(12.dp))
            Text("Taille du bouton : ${size.toInt()} dp")
            Slider(value = size, onValueChange = { size = it }, valueRange = 36f..80f,
                onValueChangeFinished = { scope.launch { container.settings.setArianeSize(size.toInt()) } })
            Text("Opacité : ${(alpha * 100).toInt()} %")
            Slider(value = alpha, onValueChange = { alpha = it }, valueRange = 0.25f..1f,
                onValueChangeFinished = { scope.launch { container.settings.setArianeAlpha(alpha) } })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { scope.launch { container.settings.setArianeButton(false) }; container.browser.message("Bouton Ariane masqué (réactivable dans Paramètres › Ariane)"); onDismiss() }) {
                    Text("Masquer le bouton")
                }
                TextButton(onClick = onOpenSettings) { Text("Tous les réglages") }
            }
        }
    }
    if (editTarget && tab != null) {
        val t = tab.arianeTarget
        var url by remember { mutableStateOf(t?.url.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editTarget = false },
            title = { Text("Adresse du sommaire") },
            text = { OutlinedTextField(url, { url = it }, singleLine = true, label = { Text("URL") }) },
            confirmButton = {
                TextButton(onClick = {
                    val clean = url.trim()
                    if (clean.startsWith("http")) container.ariane.setManual(tab, clean, t?.title ?: clean)
                    editTarget = false; onDismiss()
                }) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { editTarget = false }) { Text("Annuler") } }
        )
    }
}
