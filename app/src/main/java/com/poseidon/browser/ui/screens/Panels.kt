package com.poseidon.browser.ui.screens

import android.app.DownloadManager
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.fragment.app.FragmentActivity
import com.poseidon.browser.AppContainer
import com.poseidon.browser.adblock.DomainUtils
import com.poseidon.browser.browser.DownloadHelper
import com.poseidon.browser.cache.CacheManager
import com.poseidon.browser.data.BookmarkEntity
import com.poseidon.browser.tabs.BrowserTab
import com.poseidon.browser.ui.components.PanelScaffold
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

// ---------------------------------------------------------------- Onglets

@Composable
fun TabsPanel(container: AppContainer, onClose: () -> Unit) {
    val tabs = container.tabs
    val browser = container.browser
    @Suppress("UNUSED_VARIABLE") val rev = tabs.revision
    var showPrivate by remember { mutableStateOf(tabs.current?.isPrivate == true) }
    val list = tabs.tabs.filter { it.isPrivate == showPrivate }
    val gridState = rememberLazyGridState()
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    PanelScaffold(
        title = "Onglets",
        onBack = onClose,
        actions = {
            IconButton(onClick = { tabs.reopenClosed(); onClose() }, enabled = tabs.closedCount > 0 && !showPrivate) {
                Icon(Icons.Default.Restore, "Rouvrir l'onglet fermé")
            }
            IconButton(onClick = { tabs.closeAll(privateOnly = showPrivate); if (tabs.tabs.isEmpty()) browser.newTab(false) }, enabled = list.isNotEmpty()) {
                Icon(Icons.Default.DeleteSweep, if (showPrivate) "Fermer les onglets privés" else "Fermer tous les onglets")
            }
        }
    ) {
        TabRow(selectedTabIndex = if (showPrivate) 1 else 0) {
            Tab(selected = !showPrivate, onClick = { showPrivate = false }, text = { Text("Onglets (${tabs.tabs.count { !it.isPrivate }})") })
            Tab(selected = showPrivate, onClick = { showPrivate = true }, text = { Text("Privés (${tabs.tabs.count { it.isPrivate }})") })
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (list.isEmpty()) {
                Text(if (showPrivate) "Aucun onglet privé" else "Aucun onglet", Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = gridState,
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize().pointerInput(showPrivate) {
                    // Appui long puis glisser : réorganisation des onglets
                    detectDragGesturesAfterLongPress(
                        onDragStart = { pos ->
                            gridState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                pos.x >= info.offset.x && pos.x <= info.offset.x + info.size.width &&
                                    pos.y >= info.offset.y && pos.y <= info.offset.y + info.size.height
                            }?.let { draggingId = it.key as String; dragOffset = Offset.Zero }
                        },
                        onDrag = { change, amount ->
                            val id = draggingId ?: return@detectDragGesturesAfterLongPress
                            change.consume()
                            dragOffset += amount
                            val visible = gridState.layoutInfo.visibleItemsInfo
                            val me = visible.firstOrNull { it.key == id } ?: return@detectDragGesturesAfterLongPress
                            val cx = me.offset.x + me.size.width / 2f + dragOffset.x
                            val cy = me.offset.y + me.size.height / 2f + dragOffset.y
                            val target = visible.firstOrNull { it.key != id &&
                                cx >= it.offset.x && cx <= it.offset.x + it.size.width && cy >= it.offset.y && cy <= it.offset.y + it.size.height }
                            if (target != null) {
                                val from = tabs.tabs.indexOfFirst { it.id == id }
                                val to = tabs.tabs.indexOfFirst { it.id == target.key }
                                if (from >= 0 && to >= 0) {
                                    tabs.move(from, to)
                                    dragOffset += Offset((me.offset.x - target.offset.x).toFloat(), (me.offset.y - target.offset.y).toFloat())
                                }
                            }
                        },
                        onDragEnd = { draggingId = null; dragOffset = Offset.Zero },
                        onDragCancel = { draggingId = null; dragOffset = Offset.Zero }
                    )
                }
            ) {
                items(list, key = { it.id }) { t ->
                    val dragging = t.id == draggingId
                    TabCard(
                        tab = t,
                        selected = t === tabs.current,
                        modifier = (if (dragging) Modifier.zIndex(1f).graphicsLayer {
                            translationX = dragOffset.x; translationY = dragOffset.y; scaleX = 1.04f; scaleY = 1.04f
                        } else Modifier.animateItem()),
                        onSelect = { tabs.select(tabs.indexOf(t)); onClose() },
                        onClose = {
                            tabs.close(t)
                            if (tabs.tabs.isEmpty()) browser.newTab(false)
                        },
                        onDuplicate = { tabs.duplicate(t) },
                        onMove = { delta ->
                            val from = tabs.indexOf(t)
                            // déplacement parmi les onglets du même type
                            val same = tabs.tabs.withIndex().filter { it.value.isPrivate == t.isPrivate }.map { it.index }
                            val pos = same.indexOf(from)
                            same.getOrNull(pos + delta)?.let { tabs.move(from, it) }
                        }
                    )
                }
            }
            ExtendedFloatingActionButton(
                onClick = { browser.newTab(showPrivate); onClose() },
                icon = { Icon(if (showPrivate) Icons.Default.VisibilityOff else Icons.Default.Add, null) },
                text = { Text(if (showPrivate) "Onglet privé" else "Nouvel onglet") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
            )
        }
    }
}

@Composable
private fun TabCard(tab: BrowserTab, selected: Boolean, modifier: Modifier, onSelect: () -> Unit, onClose: () -> Unit, onDuplicate: () -> Unit, onMove: (Int) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Card(
        modifier = modifier.fillMaxWidth().clickable(onClick = onSelect)
            .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (tab.isPrivate) { Icon(Icons.Default.VisibilityOff, null, Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)) }
            Text(tab.title.ifBlank { if (tab.url.isBlank()) "Accueil" else DomainUtils.hostOf(tab.url) ?: tab.url },
                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.MoreVert, "Options", Modifier.size(18.dp)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Dupliquer") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) }, onClick = { menu = false; onDuplicate() })
                    DropdownMenuItem(text = { Text("Déplacer avant") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }, onClick = { menu = false; onMove(-1) })
                    DropdownMenuItem(text = { Text("Déplacer après") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowForward, null) }, onClick = { menu = false; onMove(1) })
                }
            }
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Close, "Fermer l'onglet", Modifier.size(18.dp)) }
        }
        Box(Modifier.fillMaxWidth().aspectRatio(0.8f).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            val thumb = tab.thumbnail
            if (thumb != null) {
                Image(thumb, null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
            } else {
                Text((DomainUtils.hostOf(tab.url) ?: "Poséidon").take(1).uppercase(), style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
            if (tab.suspended && tab.webView == null) {
                Text("en veille", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.BottomEnd).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- Historique

@Composable
fun HistoryPanel(container: AppContainer, onOpen: (String) -> Unit, onClose: () -> Unit) {
    val items by container.db.history().recent(1000).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    PanelScaffold("Historique", onClose, actions = {
        IconButton(onClick = { confirmClear = true }, enabled = items.isNotEmpty()) { Icon(Icons.Default.DeleteSweep, "Effacer l'historique") }
    }) {
        OutlinedTextField(filter, { filter = it }, singleLine = true, label = { Text("Filtrer") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
        val shown = if (filter.isBlank()) items else items.filter { it.title.contains(filter, true) || it.url.contains(filter, true) }
        if (shown.isEmpty()) Text("Aucune page", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.id }) { h ->
                Row(Modifier.fillMaxWidth().clickable { onOpen(h.url) }.padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(h.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${fmt.format(Date(h.visitedAt))} · ${DomainUtils.hostOf(h.url) ?: h.url}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { scope.launch { container.db.history().delete(h.id) } }) { Icon(Icons.Default.Close, "Supprimer") }
                }
            }
        }
    }
    if (confirmClear) ConfirmDialog("Effacer tout l'historique ?", onConfirm = { scope.launch { container.db.history().clear() } }) { confirmClear = false }
}

// ---------------------------------------------------------------- Favoris

@Composable
fun BookmarksPanel(container: AppContainer, onOpen: (String) -> Unit, onClose: () -> Unit) {
    val items by container.db.bookmarks().all().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<BookmarkEntity?>(null) }
    PanelScaffold("Favoris", onClose) {
        if (items.isEmpty()) Text("Aucun favori. Ajoutez la page ouverte depuis le menu ⋮.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f)) {
            items(items, key = { it.id }) { b ->
                Row(Modifier.fillMaxWidth().clickable { onOpen(b.url) }.padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(b.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(b.url, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { editing = b }) { Icon(Icons.Default.Edit, "Modifier") }
                    IconButton(onClick = { scope.launch { container.db.bookmarks().delete(b.id) } }) { Icon(Icons.Default.Delete, "Supprimer") }
                }
            }
        }
    }
    editing?.let { b ->
        var title by remember(b.id) { mutableStateOf(b.title) }
        var url by remember(b.id) { mutableStateOf(b.url) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Modifier le favori") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Titre") }, singleLine = true)
                    OutlinedTextField(url, { url = it }, label = { Text("Adresse") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { container.db.bookmarks().update(b.id, title.ifBlank { url }, url.trim()) }
                    editing = null
                }, enabled = url.isNotBlank()) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Annuler") } }
        )
    }
}

// ---------------------------------------------------------------- Téléchargements

@Composable
fun DownloadsPanel(container: AppContainer, activity: FragmentActivity, onClose: () -> Unit) {
    val items by container.db.downloads().all().collectAsState(initial = emptyList())
    var infos by remember { mutableStateOf<Map<Long, DownloadHelper.Info>>(emptyMap()) }
    var tick by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(items) {
        while (true) {
            infos = container.downloads.query(items.map { it.downloadId })
            tick++
            delay(1000)
        }
    }
    PanelScaffold("Téléchargements", onClose) {
        if (items.isEmpty()) Text("Aucun téléchargement", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f)) {
            items(items, key = { it.downloadId }) { d ->
                val info = infos[d.downloadId]
                val status = when (info?.status) {
                    DownloadManager.STATUS_SUCCESSFUL -> "Terminé · ${CacheManager.format(info.total.coerceAtLeast(info.downloaded))}"
                    DownloadManager.STATUS_RUNNING -> "En cours · ${CacheManager.format(info.downloaded)}" + if (info.total > 0) " / ${CacheManager.format(info.total)}" else ""
                    DownloadManager.STATUS_PENDING -> "En attente"
                    DownloadManager.STATUS_PAUSED -> "En pause (réseau)"
                    DownloadManager.STATUS_FAILED -> "Échec (code ${info.reason})"
                    null -> "Fichier retiré"
                    else -> "—"
                }
                Column(Modifier.fillMaxWidth().clickable(enabled = info?.status == DownloadManager.STATUS_SUCCESSFUL) {
                    val uri = container.downloads.uriFor(d.downloadId)
                    if (uri != null) {
                        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, d.mimeType ?: activity.contentResolver.getType(uri))
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        try { activity.startActivity(intent) } catch (e: Exception) { container.browser.message("Aucune application pour ouvrir ce fichier.") }
                    }
                }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(d.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { scope.launch { container.downloads.remove(d.downloadId, deleteFile = info?.status != DownloadManager.STATUS_SUCCESSFUL) } }) {
                            Icon(Icons.Default.Close, if (info?.status == DownloadManager.STATUS_SUCCESSFUL) "Retirer de la liste" else "Annuler")
                        }
                    }
                    if (info?.status == DownloadManager.STATUS_RUNNING && info.total > 0) {
                        LinearProgressIndicator(progress = { info.downloaded.toFloat() / info.total }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                }
            }
        }
        Text("Les fichiers sont enregistrés dans le dossier « Téléchargements » du téléphone.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
    }
}

@Composable
fun ConfirmDialog(title: String, text: String? = null, confirm: String = "Confirmer", onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = text?.let { { Text(it) } },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}
