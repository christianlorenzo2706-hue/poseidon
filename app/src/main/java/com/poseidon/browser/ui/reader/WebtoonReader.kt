package com.poseidon.browser.ui.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.Build
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.poseidon.browser.reader.ImageInfo
import com.poseidon.browser.reader.PageState
import com.poseidon.browser.reader.ReaderController
import com.poseidon.browser.reader.ReaderMath
import com.poseidon.browser.reader.ReaderSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext

/** Élément de la liste continue : une tranche d'image, ou un emplacement en attente de chargement. */
data class StripEntry(val image: Int, val slice: Int, val sliceCount: Int, val top: Int = 0, val bottom: Int = 0) {
    val key get() = "$image:$slice"
}

/**
 * Décodage des bandes verticales par tranches (BitmapRegionDecoder) avec un cache
 * borné : la mémoire reste limitée même pour des bandes de plusieurs dizaines de milliers de pixels.
 */
class StripDecoder(maxBytes: Int) {
    private val decoders = HashMap<String, BitmapRegionDecoder?>()
    private val cache = object : LruCache<String, Bitmap>(maxBytes) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    fun cached(key: String): Bitmap? = cache.get(key)

    private var closed = false

    @Suppress("DEPRECATION")
    private fun decoderFor(path: String): BitmapRegionDecoder? = synchronized(decoders) {
        if (closed) return null
        decoders.getOrPut(path) {
            try {
                if (Build.VERSION.SDK_INT >= 31) BitmapRegionDecoder.newInstance(path) else BitmapRegionDecoder.newInstance(path, false)
            } catch (_: Exception) {
                null
            }
        }
    }

    fun decode(info: ImageInfo, e: StripEntry, targetWidth: Int): Bitmap? {
        val key = info.file.path + "#" + e.slice
        cache.get(key)?.let { return it }
        val sample = ReaderMath.sampleSizeFor(info.width, targetWidth)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val bmp = try {
            val d = if (supportsRegions(info)) decoderFor(info.file.path) else null
            if (d != null) synchronized(d) { d.decodeRegion(Rect(0, e.top, info.width, e.bottom), opts) }
            else if (e.sliceCount == 1) BitmapFactory.decodeFile(info.file.path, opts) // format sans décodage par régions (GIF…)
            else null
        } catch (_: OutOfMemoryError) {
            cache.evictAll(); null
        } catch (_: Exception) {
            null
        } ?: return null
        cache.put(key, bmp)
        return bmp
    }

    fun close() {
        synchronized(decoders) {
            closed = true
            decoders.values.forEach { d -> d?.let { synchronized(it) { it.recycle() } } }
            decoders.clear()
        }
        cache.evictAll()
    }

    companion object {
        private val regionMimes = setOf("image/jpeg", "image/png", "image/webp", "image/heif", "image/heic")
        /** Une image dont le format n'accepte pas le décodage par régions (GIF…) est affichée en une seule tranche. */
        fun supportsRegions(info: ImageInfo) = info.mime?.lowercase() in regionMimes
    }
}

fun stripEntries(session: ReaderSession): List<StripEntry> {
    val out = ArrayList<StripEntry>()
    for (i in session.pages.indices) {
        val st = session.states[i]
        if (st is PageState.Ready) {
            val info = st.info
            val ranges = if (StripDecoder.supportsRegions(info)) ReaderMath.slices(info.width, info.height) else listOf(0 until info.height)
            ranges.forEachIndexed { s, r -> out += StripEntry(i, s, ranges.size, r.first, r.last + 1) }
        } else out += StripEntry(i, -1, 1)
    }
    return out
}

@OptIn(ExperimentalCoroutinesApi::class)
private val decodeDispatcher = Dispatchers.IO.limitedParallelism(2)

@Composable
fun WebtoonReader(
    session: ReaderSession,
    controller: ReaderController,
    list: LazyListState,
    entries: List<StripEntry>,
    decoder: StripDecoder,
    onTap: () -> Unit,
    onRetry: (Int) -> Unit,
    hermes: com.poseidon.browser.hermes.HermesController.HermesSession? = null,
    showOriginal: Boolean = false,
    /** Appui en coordonnées de l'image d'origine (Hermès) ; null = pas d'interception. */
    onSourceTap: ((Int, Float, Float) -> Boolean)? = null,
    selectTaps: Boolean = false
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
        val screenH = maxHeight
        fun clampX(x: Float) = x.coerceIn(-(scale - 1f) * widthPx / 2f, (scale - 1f) * widthPx / 2f)
        Box(
            Modifier.fillMaxSize()
                // Pincement à deux doigts (prioritaire sur le défilement) et déplacement horizontal quand zoomé.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        do {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = ev.changes.count { it.pressed }
                            if (pressed >= 2) {
                                scale = (scale * ev.calculateZoom()).coerceIn(1f, 4f)
                                offsetX = clampX(offsetX + ev.calculatePan().x)
                                ev.changes.forEach { it.consume() }
                            } else if (pressed == 1 && scale > 1f) {
                                offsetX = clampX(offsetX + ev.changes.first().positionChange().x)
                            }
                        } while (ev.changes.any { it.pressed })
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onTap() },
                        onDoubleTap = { p: Offset ->
                            if (scale > 1.05f) { scale = 1f; offsetX = 0f }
                            else { scale = 2f; offsetX = clampX((widthPx / 2f - p.x) * 1f) }
                        }
                    )
                }
        ) {
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale; scaleY = scale; translationX = offsetX
                }
            ) {
                items(entries, key = { it.key }) { e ->
                    if (e.slice < 0) {
                        val page = session.pages[e.image]
                        LaunchedEffect(e.image) { controller.load(session, e.image) }
                        val ratio = if (page.hintWidth > 0 && page.hintHeight > 0) page.hintWidth.toFloat() / page.hintHeight else 0f
                        Box(
                            (if (ratio > 0f) Modifier.fillMaxWidth().aspectRatio(ratio.coerceAtLeast(0.05f)) else Modifier.fillMaxWidth().height(screenH)),
                            contentAlignment = Alignment.Center
                        ) {
                            when (val st = session.states[e.image]) {
                                is PageState.Failed -> PageMessage(st.message) { onRetry(e.image) }
                                else -> CircularProgressIndicator(color = Color.White)
                            }
                        }
                    } else {
                        val info = (session.states[e.image] as? PageState.Ready)?.info
                        if (info != null) StripSlice(
                            decoder, info, e, widthPx.toInt(),
                            overlay = if (showOriginal) null else hermes?.overlays?.get(e.image),
                            // n'intercepte les appuis que si nécessaire (mode Sélectif ou pastille), pour garder le double appui
                            onSourceTap = onSourceTap?.takeIf { selectTaps || hermes?.overlays?.get(e.image)?.bubbles?.any { b -> !b.fit.fits } == true }
                                ?.let { f -> { x: Float, y: Float -> f(e.image, x, y) } },
                            onTap = onTap
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StripSlice(
    decoder: StripDecoder, info: ImageInfo, e: StripEntry, targetWidth: Int,
    overlay: com.poseidon.browser.hermes.rendering.HermesOverlay? = null,
    onSourceTap: ((Float, Float) -> Boolean)? = null,
    onTap: () -> Unit = {}
) {
    val key = info.file.path + "#" + e.slice
    var bmp by remember(key) { mutableStateOf(decoder.cached(key)) }
    if (bmp == null) {
        LaunchedEffect(key) {
            bmp = withContext(decodeDispatcher) { decoder.decode(info, e, targetWidth) }
        }
    }
    val ratio = info.width.toFloat() / (e.bottom - e.top).coerceAtLeast(1)
    var mod = Modifier.fillMaxWidth().aspectRatio(ratio.coerceAtLeast(0.01f))
    if (overlay != null) {
        // Calque Hermès : coordonnées d'origine ramenées à la tranche affichée.
        mod = mod.drawWithContent {
            drawContent()
            val k = size.width / info.width
            drawIntoCanvas { c ->
                val nc = c.nativeCanvas
                nc.save()
                nc.clipRect(0f, 0f, size.width, size.height)
                nc.scale(k, k)
                nc.translate(0f, -e.top.toFloat())
                overlay.draw(nc, info.width, e.top.toFloat(), e.bottom.toFloat())
                nc.restore()
            }
        }
    }
    if (onSourceTap != null) {
        mod = mod.pointerInput(onSourceTap, info.width, e.top) {
            detectTapGestures { p ->
                val k = info.width / size.width.toFloat()
                if (!onSourceTap(p.x * k, e.top + p.y * k)) onTap()
            }
        }
    }
    Box(mod) {
        bmp?.let {
            Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        }
    }
}

/** Libère les décodeurs quand le lecteur se ferme. */
@Composable
fun rememberStripDecoder(): StripDecoder {
    val decoder = remember {
        val max = (Runtime.getRuntime().maxMemory() / 6).toInt().coerceIn(16 * 1024 * 1024, 96 * 1024 * 1024)
        StripDecoder(max)
    }
    DisposableEffect(decoder) { onDispose { decoder.close() } }
    return decoder
}

