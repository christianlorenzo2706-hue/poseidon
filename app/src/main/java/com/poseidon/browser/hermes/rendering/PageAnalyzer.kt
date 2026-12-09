package com.poseidon.browser.hermes.rendering

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import com.poseidon.browser.hermes.Box
import com.poseidon.browser.hermes.BubbleDetector
import com.poseidon.browser.hermes.BubbleGrouper
import com.poseidon.browser.hermes.GrayImage
import com.poseidon.browser.hermes.Inpaint
import com.poseidon.browser.hermes.OcrLine
import com.poseidon.browser.hermes.TextFitter
import com.poseidon.browser.hermes.TextGroup
import com.poseidon.browser.reader.ImageInfo
import java.io.File

/**
 * Analyse des bulles et préparation du rendu, à partir du fichier d'origine (jamais du bitmap affiché).
 * Toutes les fonctions sont bloquantes : à appeler hors du fil principal.
 */
class PageAnalyzer(private val patchDir: File) {

    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }

    @Suppress("DEPRECATION")
    private fun decoder(info: ImageInfo): BitmapRegionDecoder? = try {
        if (Build.VERSION.SDK_INT >= 31) BitmapRegionDecoder.newInstance(info.file.path) else BitmapRegionDecoder.newInstance(info.file.path, false)
    } catch (_: Exception) { null }

    private fun decodeRegion(info: ImageInfo, d: BitmapRegionDecoder?, b: Box, sample: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        if (d != null) return d.decodeRegion(Rect(b.left, b.top, b.right, b.bottom), opts)
        val whole = BitmapFactory.decodeFile(info.file.path, opts) ?: return null
        val x = b.left / sample; val y = b.top / sample
        val w = (b.width / sample).coerceAtMost(whole.width - x).coerceAtLeast(1)
        val h = (b.height / sample).coerceAtMost(whole.height - y).coerceAtLeast(1)
        val c = Bitmap.createBitmap(whole, x, y, w, h)
        if (c !== whole) whole.recycle()
        return c
    }

    /** Regroupe les lignes en bulles, détecte le contour de chaque bulle et marque les onomatopées. */
    fun groups(info: ImageInfo, lines: List<OcrLine>, rightToLeft: Boolean): List<TextGroup> {
        val grouped = BubbleGrouper.group(lines, rightToLeft)
        if (grouped.isEmpty()) return emptyList()
        val sizes = grouped.map { g -> g.map { it.charSize }.sorted()[g.size / 2] }
        val median = sizes.sorted()[sizes.size / 2]
        val d = decoder(info)
        try {
            return grouped.mapIndexed { id, g ->
                val textBox = Box.unionOf(g.map { it.box })
                val vertical = g.first().vertical
                val text = BubbleGrouper.joinText(g)
                val cs = sizes[id]
                val det = detectBubble(info, d, textBox, cs)
                TextGroup(
                    id = id, lines = g, textBox = textBox, vertical = vertical, text = text,
                    bubble = det.bubble, spans = det.spans,
                    sfx = BubbleGrouper.looksLikeSfx(cs, median, det.bubble != null, text),
                    background = det.backgroundLum
                )
            }
        } finally {
            d?.recycle()
        }
    }

    /** Fenêtre autour du texte, réduite à ~500 px de côté, puis remplissage (BubbleDetector). */
    private fun detectBubble(info: ImageInfo, d: BitmapRegionDecoder?, textBox: Box, cs: Int): BubbleDetector.Result {
        // la bulle peut être bien plus haute ou large que le texte (deux lignes dans une grande bulle) : fenêtre carrée
        val pad = (maxOf(textBox.width, textBox.height) * 1.3f + cs * 6).toInt()
        val window = textBox.inflate(pad, pad).clamp(info.width, info.height)
        var sample = 1
        while (maxOf(window.width, window.height) / sample > 1100) sample *= 2
        val bmp = try { decodeRegion(info, d, window, sample) } catch (_: Exception) { null } ?: return BubbleDetector.Result(null, emptyList(), 255)
        try {
            val w = bmp.width; val h = bmp.height
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            for (i in px.indices) px[i] = Inpaint.luminance(px[i])
            val scale = w.toFloat() / window.width
            val local = textBox.offset(-window.left, -window.top)
            val edges = BubbleDetector.WindowEdges(
                left = window.left == 0, top = window.top == 0, right = window.right >= info.width, bottom = window.bottom >= info.height
            )
            val r = BubbleDetector.detect(GrayImage(w, h, px), local, scale, edges)
            return r.copy(
                bubble = r.bubble?.offset(window.left, window.top),
                spans = r.spans.map { it.copy(y = it.y + window.top, x0 = it.x0 + window.left, x1 = it.x1 + window.left) }
            )
        } finally {
            bmp.recycle()
        }
    }

    /**
     * Nettoyage des seuls pixels d'encre du texte d'origine : zone autour du texte, masque des traits
     * (dilaté), limité à l'intérieur de la bulle, comblé par le fond voisin. Écrit un PNG transparent
     * hors des pixels nettoyés. Renvoie la zone couverte, ou null si rien à nettoyer.
     */
    fun cleanPatch(info: ImageInfo, g: TextGroup, name: String): Pair<Box, File>? {
        val cs = g.lines.map { it.charSize }.sorted()[g.lines.size / 2]
        // dans une bulle, marge large (la boîte OCR rogne parfois la première lettre) : le masque reste limité à l'intérieur
        val m = if (g.inBubble) cs else (cs * 0.35f).toInt()
        val region = g.textBox.inflate(m + 2, (cs * 0.5f).toInt() + 2).let { r -> g.bubble?.let { b -> Box(maxOf(r.left, b.left), maxOf(r.top, b.top), minOf(r.right, b.right), minOf(r.bottom, b.bottom)) } ?: r }.clamp(info.width, info.height)
        if (region.width <= 2 || region.height <= 2) return null
        var sample = 1
        while ((region.width / sample).toLong() * (region.height / sample) > 1_500_000L) sample *= 2
        val d = decoder(info)
        val bmp = try { decodeRegion(info, d, region, sample) } catch (_: Exception) { null } finally { d?.recycle() } ?: return null
        try {
            val w = bmp.width; val h = bmp.height
            val argb = IntArray(w * h)
            bmp.getPixels(argb, 0, w, 0, 0, w, h)
            val lum = IntArray(w * h) { Inpaint.luminance(argb[it]) }
            val bg = if (g.inBubble) BubbleDetector.percentile(lum, 0.9f) else BubbleDetector.percentile(lum, 0.5f)
            val dil = ((cs / sample) / 12).coerceIn(1, 4)
            val mask = BubbleDetector.inkMask(lum, w, h, bg, delta = 55, dilate = dil)
            // jamais au-delà de l'intérieur de la bulle (le trait du contour reste intact)
            if (g.spans.isNotEmpty()) {
                val rows = g.spans.associateBy { it.y }
                val byRow = HashMap<Int, IntArray>()
                for (y in 0 until h) {
                    val sy = region.top + y * sample
                    val span = rows[sy] ?: rows.entries.minByOrNull { kotlin.math.abs(it.key - sy) }?.takeIf { kotlin.math.abs(it.key - sy) <= sample * 4 }?.value
                    byRow[y] = if (span == null) intArrayOf(1, 0) else intArrayOf((span.x0 - region.left) / sample, (span.x1 - region.left) / sample)
                }
                for (y in 0 until h) {
                    val (x0, x1) = byRow.getValue(y).let { it[0] to it[1] }
                    for (x in 0 until w) if (x < x0 || x > x1) mask[y * w + x] = false
                }
            }
            if (mask.none { it }) return null
            val out = Inpaint.fill(argb, w, h, mask)
            val patch = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
            patchDir.mkdirs()
            val f = File(patchDir, "$name.png")
            try { f.outputStream().use { patch.compress(Bitmap.CompressFormat.PNG, 100, it) } } finally { patch.recycle() }
            return region to f
        } finally {
            bmp.recycle()
        }
    }

    /** Taille minimale lisible (pixels de l'image) : ~2,2 % de la largeur de page, au moins 12 px. */
    fun minFontSize(pageWidth: Int) = maxOf(12f, minOf(pageWidth, 1400) * 0.022f)

    fun area(g: TextGroup): TextFitter.Area =
        if (g.bubble != null) TextFitter.Area(g.bubble, g.spans, padding = 0.1f)
        else TextFitter.Area(g.textBox.inflate(g.textBox.width / 10, g.textBox.height / 10), emptyList(), padding = 0.02f)

    fun fit(text: String, g: TextGroup, pageWidth: Int): TextFitter.Fit {
        val cs = g.lines.map { it.charSize }.sorted()[g.lines.size / 2]
        val min = minFontSize(pageWidth)
        val max = maxOf(min, cs * 1.45f)
        val p = Paint(paint)
        return TextFitter.fit(text, area(g), min, max) { s, size -> p.textSize = size; p.measureText(s) }
    }
}
