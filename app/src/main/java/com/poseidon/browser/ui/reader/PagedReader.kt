package com.poseidon.browser.ui.reader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PointF
import android.net.Uri
import android.view.MotionEvent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.poseidon.browser.reader.FitMode
import com.poseidon.browser.reader.PageState
import com.poseidon.browser.reader.ReaderMath
import com.poseidon.browser.reader.ReaderSession
import com.poseidon.browser.reader.ReadingDirection

/**
 * Vue d'une page : décodage hors du fil principal et découpage en tuiles
 * (SubsamplingScaleImageView) à partir du fichier d'origine, sans recompression.
 */
@SuppressLint("ClickableViewAccessibility")
class PageImageView(context: Context) : SubsamplingScaleImageView(context) {
    var path: String? = null
    var fit: FitMode = FitMode.AUTO
    var onTap: ((Float) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    /** Appui en coordonnées de l'image d'origine ; renvoie vrai s'il est consommé (Hermès : pastille, mode Sélectif). */
    var onSourceTap: ((Float, Float) -> Boolean)? = null
    /** Calque Hermès (traduction), dessiné au-dessus de l'image d'origine qui reste intacte. */
    var overlay: com.poseidon.browser.hermes.rendering.HermesOverlay? = null
        set(v) { if (field !== v) { field = v; invalidate() } }
    var showOriginal = false
        set(v) { if (field != v) { field = v; invalidate() } }
    private var downX = 0f
    private var downY = 0f
    private val origin = PointF()

    init {
        setMinimumScaleType(SCALE_TYPE_CUSTOM)
        setDoubleTapZoomStyle(ZOOM_FOCUS_CENTER)
        setPanLimit(PAN_LIMIT_INSIDE)
        setOnImageEventListener(object : DefaultOnImageEventListener() {
            override fun onReady() = applyFit()
            override fun onImageLoadError(e: Exception) { onError?.invoke("Image illisible (${e.javaClass.simpleName}).") }
        })
        setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN) { downX = e.x; downY = e.y }; false }
        setOnClickListener {
            if (width <= 0) return@setOnClickListener
            val src = if (isReady) viewToSourceCoord(downX, downY) else null
            if (src != null && onSourceTap?.invoke(src.x, src.y) == true) return@setOnClickListener
            onTap?.invoke(downX / width)
        }
        addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob -> if (r - l != or - ol || b - t != ob - ot) post { applyFit() } }
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val o = overlay ?: return
        if (showOriginal || !isReady) return
        // Calque en coordonnées d'origine : suit le zoom et le déplacement, sans nouvelle analyse.
        sourceToViewCoord(0f, 0f, origin) ?: return
        canvas.save()
        canvas.translate(origin.x, origin.y)
        canvas.scale(scale, scale)
        o.draw(canvas, sWidth)
        canvas.restore()
    }

    fun applyFit() {
        if (!isReady || width <= 0 || height <= 0) return
        val s = ReaderMath.fitScale(fit, width, height, sWidth, sHeight)
        minScale = s
        maxScale = maxOf(s * 6f, 3f)
        setDoubleTapZoomScale(maxOf(s * 2.5f, minOf(1f, s * 4f)))
        val tall = sHeight * s > height
        setScaleAndCenter(s, PointF(sWidth / 2f, if (tall) height / 2f / s else sHeight / 2f))
    }

    /** Taille réelle : 1 pixel de l'image = 1 pixel de l'écran. */
    fun showActualSize() {
        if (!isReady) return
        val c = center ?: PointF(sWidth / 2f, sHeight / 2f)
        maxScale = maxOf(maxScale, 1f)
        animateScaleAndCenter(1f, c)?.withDuration(200)?.start()
    }

    fun load(newPath: String) {
        if (path == newPath) return
        path = newPath
        setImage(ImageSource.uri(Uri.fromFile(java.io.File(newPath))))
    }
}

@Composable
fun PagedReader(
    session: ReaderSession,
    pager: PagerState,
    direction: ReadingDirection,
    fit: FitMode,
    views: MutableMap<Int, PageImageView>,
    onTapZone: (Float) -> Unit,
    onRetry: (Int) -> Unit,
    hermes: com.poseidon.browser.hermes.HermesController.HermesSession? = null,
    showOriginal: Boolean = false,
    onSourceTap: (Int, Float, Float) -> Boolean = { _, _, _ -> false }
) {
    HorizontalPager(
        state = pager,
        reverseLayout = direction == ReadingDirection.RTL,
        beyondViewportPageCount = 1,
        key = { it },
        modifier = Modifier.fillMaxSize()
    ) { i ->
        val st = session.states[i]
        Box(
            // Pendant le chargement (ou en cas d'erreur), les zones de toucher restent actives.
            if (st is PageState.Ready) Modifier.fillMaxSize()
            else Modifier.fillMaxSize().pointerInput(i) { detectTapGestures { p -> onTapZone(p.x / size.width.coerceAtLeast(1)) } },
            contentAlignment = Alignment.Center
        ) {
            when (st) {
                is PageState.Ready -> {
                    var decodeError by remember(st.info.file.path) { mutableStateOf<String?>(null) }
                    AndroidView(
                        factory = { ctx -> PageImageView(ctx) },
                        modifier = Modifier.fillMaxSize(),
                        update = { v ->
                            views[i] = v
                            v.onTap = onTapZone
                            v.onSourceTap = { x, y -> onSourceTap(i, x, y) }
                            v.overlay = hermes?.overlays?.get(i)
                            v.showOriginal = showOriginal
                            v.onError = { decodeError = it }
                            if (v.fit != fit) { v.fit = fit; v.applyFit() }
                            v.load(st.info.file.path)
                        },
                        onRelease = { v ->
                            if (views[i] === v) views.remove(i)
                            v.overlay = null
                            v.recycle()
                        }
                    )
                    decodeError?.let { PageMessage(it, onRetry = null) }
                }
                is PageState.Failed -> PageMessage(st.message) { onRetry(i) }
                else -> CircularProgressIndicator(color = Color.White)
            }
        }
    }
}

@Composable
fun PageMessage(text: String, onRetry: (() -> Unit)?) {
    Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = Color.White, textAlign = TextAlign.Center)
        if (onRetry != null) {
            Spacer(Modifier.height(12.dp))
            Button(onClick = onRetry) { Text("Recharger l'image") }
        }
    }
}
