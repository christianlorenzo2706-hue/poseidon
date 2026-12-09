package com.poseidon.browser.ui.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.poseidon.browser.AppContainer
import com.poseidon.browser.browser.LongPressTarget
import com.poseidon.browser.reader.ImageCandidate
import com.poseidon.browser.reader.ImageDetection
import com.poseidon.browser.reader.ReaderFallback
import com.poseidon.browser.reader.ReaderMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Menu de l'appui long sur une image ou un lien. */
@Composable
fun LongPressMenu(container: AppContainer, target: LongPressTarget, onDismiss: () -> Unit) {
    val browser = container.browser
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun copy(label: String, text: String) {
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, text))
        browser.message("$label copié")
    }
    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(vertical = 8.dp)) {
                val img = target.imageUrl
                val link = target.linkUrl
                Text(
                    (link ?: img ?: "").let { if (it.startsWith("data:")) "Image intégrée à la page" else it },
                    style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.outline
                )
                if (img != null) {
                    MenuItem("Lire en plein écran") { onDismiss(); container.reader.openFromPage(target.tab, img) }
                    if (img.startsWith("http")) {
                        MenuItem("Ouvrir l'image dans un nouvel onglet") { onDismiss(); browser.openInNewTab(img, target.tab) }
                        MenuItem("Télécharger l'image") { onDismiss(); browser.download(img, target.tab) }
                        MenuItem("Copier l'adresse de l'image") { onDismiss(); copy("Adresse de l'image", img) }
                    }
                }
                if (link != null) {
                    if (img != null) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    MenuItem("Ouvrir le lien dans un nouvel onglet") { onDismiss(); browser.openInNewTab(link, target.tab) }
                    if (!target.tab.isPrivate) {
                        MenuItem("Ouvrir le lien dans un onglet privé") {
                            onDismiss(); container.tabs.newTab(link, isPrivate = true, select = true, afterCurrent = true)
                        }
                    }
                    MenuItem("Copier le lien") { onDismiss(); copy("Lien", link) }
                }
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, onClick: () -> Unit) {
    Text(label, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp))
}

/** Aucune image détectée : choix manuel, capture de l'affichage, ou signalement clair de l'incompatibilité. */
@Composable
fun FallbackDialog(container: AppContainer, f: ReaderFallback) {
    val reader = container.reader
    var picking by remember { mutableStateOf(false) }
    if (picking && f.candidates.isNotEmpty()) {
        ManualPicker(container, f, onDismiss = { picking = false })
        return
    }
    AlertDialog(
        onDismissRequest = { reader.fallback = null },
        title = { Text("Mode lecture") },
        text = {
            Column {
                Text(f.reason)
                Spacer(Modifier.height(10.dp))
                if (f.candidates.isNotEmpty()) Text("${f.candidates.size} image(s) trouvée(s) sur la page peuvent être choisies à la main.", style = MaterialTheme.typography.bodySmall)
                Text("La capture enregistre ce que la page affiche déjà à l'écran (aucune protection n'est contournée).", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                if (f.candidates.isNotEmpty()) FallbackAction("Choisir les images…") { picking = true }
                FallbackAction("Capturer l'écran affiché") { reader.capture(f.tab, scrolling = false) }
                FallbackAction("Capturer toute la page (défilement)") { reader.capture(f.tab, scrolling = true) }
            }
        },
        confirmButton = { TextButton(onClick = { reader.fallback = null }) { Text("Fermer") } }
    )
}

@Composable
private fun FallbackAction(label: String, onClick: () -> Unit) {
    Text(
        label, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)
    )
}

@Composable
private fun ManualPicker(container: AppContainer, f: ReaderFallback, onDismiss: () -> Unit) {
    val selected = remember {
        mutableStateListOf<Int>().apply { f.candidates.forEachIndexed { i, c -> if (ImageDetection.isLargeEnough(c)) add(i) } }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().padding(12.dp), shape = RoundedCornerShape(16.dp)) {
            Column {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Choisir les images", fontWeight = FontWeight.SemiBold)
                        Text("${selected.size} sélectionnée(s) · ordre de la page", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = {
                        if (selected.size == f.candidates.size) selected.clear()
                        else { selected.clear(); selected.addAll(f.candidates.indices) }
                    }) { Text(if (selected.size == f.candidates.size) "Aucune" else "Toutes") }
                }
                LazyVerticalGrid(
                    GridCells.Adaptive(104.dp), Modifier.weight(1f).padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(f.candidates, key = { i, c -> "$i:${c.url.hashCode()}" }) { i, c ->
                        val on = i in selected
                        Box(
                            Modifier.aspectRatio(0.7f).background(Color(0xFF202020), RoundedCornerShape(8.dp))
                                .border(if (on) 3.dp else 0.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(8.dp))
                                .clickable { if (on) selected.remove(i) else selected.add(i) }
                        ) {
                            Thumb(container, f, c)
                            if (on) Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp))
                            val dims = if (c.hasSize) "${c.width}×${c.height}" else "taille ?"
                            Text(dims, fontSize = 10.sp, color = Color.White, modifier = Modifier.align(Alignment.BottomStart)
                                .background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 4.dp))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Retour") }
                    Spacer(Modifier.width(8.dp))
                    TextButton(enabled = selected.isNotEmpty(), onClick = {
                        container.reader.openManual(f, selected.sorted().map { f.candidates[it] })
                    }) { Text("Lire (${selected.size})") }
                }
            }
        }
    }
}

@Composable
private fun Thumb(container: AppContainer, f: ReaderFallback, c: ImageCandidate) {
    var bmp by remember(c.url) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(c.url) { mutableStateOf(false) }
    LaunchedEffect(c.url) {
        val r = runCatching {
            val info = container.reader.loader.load(c.url, f.tab.url, f.tab.webView?.settings?.userAgentString, f.tab.isPrivate)
            withContext(Dispatchers.IO) {
                val o = BitmapFactory.Options().apply { inSampleSize = ReaderMath.sampleSizeFor(info.width, 200) }
                BitmapFactory.decodeFile(info.file.path, o)?.asImageBitmap()
            }
        }
        bmp = r.getOrNull()
        failed = bmp == null
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val b = bmp
        when {
            b != null -> Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            failed -> Text("Illisible", fontSize = 11.sp, color = Color.Gray)
            else -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
    }
}

/** Opération en cours (détection, capture), annulable. */
@Composable
fun BusyOverlay(text: String, onCancel: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(enabled = true, onClick = {}), contentAlignment = Alignment.Center) {
        Card {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                Spacer(Modifier.width(16.dp))
                Text(text)
                Spacer(Modifier.width(12.dp))
                TextButton(onClick = onCancel) { Text("Annuler") }
            }
        }
    }
}
