package com.poseidon.browser.hermes

import kotlin.math.max
import kotlin.math.min

/**
 * Mise en page du texte traduit à l'intérieur de la forme de la bulle : taille de police automatique
 * (recherche dichotomique), retour à la ligne par mots, chaque ligne limitée à la largeur réelle de la
 * bulle à sa hauteur. Si même la taille minimale lisible ne tient pas, [Fit.fits] est faux et l'appelant
 * affiche une pastille (« popup ») au lieu de déborder.
 */
object TextFitter {

    fun interface Measure { fun width(text: String, size: Float): Float }

    data class Line(val text: String, val centerX: Float, val top: Float)
    data class Fit(val size: Float, val lineHeight: Float, val lines: List<Line>, val fits: Boolean)

    const val LINE_SPACING = 1.12f

    /** Zone disponible : forme de la bulle (rangées) ou, à défaut, rectangle. Marges intérieures [padding] (fraction). */
    class Area(val box: Box, spans: List<Span>, padding: Float = 0.1f) {
        private val padX = (box.width * padding).toInt()
        private val padY = (box.height * padding * 0.8f).toInt()
        val top = box.top + padY
        val bottom = box.bottom - padY
        private val rows: Map<Int, Span> = spans.associateBy { it.y }
        private val sortedYs = spans.map { it.y }.sorted()

        /** Intervalle horizontal utilisable entre y0 et y1 : intersection des rangées couvertes. */
        fun usable(y0: Float, y1: Float): Pair<Float, Float> {
            if (rows.isEmpty()) return (box.left + padX).toFloat() to (box.right - padX).toFloat()
            var l = Float.NEGATIVE_INFINITY; var r = Float.POSITIVE_INFINITY; var any = false
            for (y in sortedYs) {
                if (y < y0 || y > y1) continue
                val s = rows.getValue(y); any = true
                l = max(l, s.x0.toFloat()); r = min(r, s.x1.toFloat())
            }
            if (!any) return 0f to 0f
            val inset = (r - l) * 0.06f + padX * 0.4f
            return (l + inset) to (r - inset)
        }
    }

    fun tokens(text: String): List<String> {
        val t = text.trim().replace(Regex("\\s+"), " ")
        if (t.isEmpty()) return emptyList()
        return if (t.contains(' ')) t.split(' ') else if (t.length > 6 && t.none { it.isWhitespace() } && t.any { it.code > 0x2E80 }) t.map { it.toString() } else listOf(t)
    }

    /** Essaie une taille : renvoie la mise en page ou null si le texte ne tient pas. */
    fun layoutAt(text: String, area: Area, size: Float, measure: Measure): List<Line>? {
        val words = tokens(text)
        if (words.isEmpty()) return emptyList()
        val lh = size * LINE_SPACING
        val available = area.bottom - area.top
        val cjk = !text.trim().contains(' ') && words.size > 1
        val sep = if (cjk) "" else " "
        var lineCount = 1
        repeat(6) {
            val blockH = lineCount * lh
            if (blockH > available + 0.5f) return null
            val startY = area.top + (available - blockH) / 2f
            val lines = ArrayList<Line>()
            var i = 0
            var row = 0
            while (i < words.size) {
                val y0 = startY + row * lh
                val (l, r) = area.usable(y0, y0 + lh)
                val maxW = r - l
                if (maxW <= size) return null
                var cur = words[i]
                if (measure.width(cur, size) > maxW) return null // un mot ne tient pas à cette taille
                i++
                while (i < words.size) {
                    val cand = cur + sep + words[i]
                    if (measure.width(cand, size) <= maxW) { cur = cand; i++ } else break
                }
                lines += Line(cur, (l + r) / 2f, y0)
                row++
            }
            if (lines.size == lineCount) return lines
            if (lines.size * lh > available + 0.5f) return null
            lineCount = lines.size
        }
        return null
    }

    fun fit(text: String, area: Area, minSize: Float, maxSize: Float, measure: Measure): Fit {
        var lo = minSize; var hi = max(minSize, maxSize)
        var best: List<Line>? = layoutAt(text, area, lo, measure)
        if (best == null) {
            return Fit(minSize, minSize * LINE_SPACING, emptyList(), false)
        }
        var bestSize = lo
        repeat(12) {
            val mid = (lo + hi) / 2f
            val l = layoutAt(text, area, mid, measure)
            if (l != null) { best = l; bestSize = mid; lo = mid } else hi = mid
            if (hi - lo < 0.5f) return@repeat
        }
        return Fit(bestSize, bestSize * LINE_SPACING, best!!, true)
    }

    /** Nombre de caractères approximatif qui tiendrait à la taille minimale (indication pour le mode en ligne). */
    fun capacity(area: Area, minSize: Float, avgCharWidth: Float = 0.55f): Int {
        val h = area.bottom - area.top
        val lines = (h / (minSize * LINE_SPACING)).toInt().coerceAtLeast(1)
        val (l, r) = area.usable(area.top.toFloat(), area.bottom.toFloat())
        val w = max(r - l, area.box.width * 0.6f)
        return (lines * w / (minSize * avgCharWidth)).toInt().coerceAtLeast(4)
    }
}
