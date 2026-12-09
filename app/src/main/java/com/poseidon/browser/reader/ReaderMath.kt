package com.poseidon.browser.reader

import java.net.URI

enum class ReaderMode(val label: String) { AUTO("Automatique"), PAGED("Pages (horizontal)"), WEBTOON("Défilement continu (webtoon)") }
enum class ReadingDirection(val label: String) { LTR("Gauche → droite"), RTL("Droite → gauche (manga japonais)") }
enum class FitMode(val label: String) { AUTO("Automatique"), WIDTH("Ajuster à la largeur"), HEIGHT("Ajuster à la hauteur"), PAGE("Page entière") }

/** Pure reader computations (unit-tested). */
object ReaderMath {
    /** Minimum (fitted) scale for an image of sw×sh shown in a vw×vh view. */
    fun fitScale(mode: FitMode, vw: Int, vh: Int, sw: Int, sh: Int): Float {
        if (vw <= 0 || vh <= 0 || sw <= 0 || sh <= 0) return 1f
        val byWidth = vw.toFloat() / sw
        val byHeight = vh.toFloat() / sh
        return when (mode) {
            FitMode.WIDTH -> byWidth
            FitMode.HEIGHT -> byHeight
            FitMode.PAGE -> minOf(byWidth, byHeight)
            // Long strip (taller than the screen ratio by 30 %): fill the width; otherwise whole page.
            FitMode.AUTO -> if (sh.toFloat() / sw > vh.toFloat() / vw * 1.3f) byWidth else minOf(byWidth, byHeight)
        }
    }

    /** Sample size (power of two) so the decoded width stays ≥ target width. */
    fun sampleSizeFor(sourceWidth: Int, targetWidth: Int): Int {
        if (sourceWidth <= 0 || targetWidth <= 0) return 1
        var s = 1
        while (sourceWidth / (s * 2) >= targetWidth) s *= 2
        return s
    }

    /** Horizontal slices (source pixels) used to display a long strip with bounded memory. */
    fun slices(sourceWidth: Int, sourceHeight: Int, maxSliceHeight: Int = 2048): List<IntRange> {
        if (sourceWidth <= 0 || sourceHeight <= 0) return emptyList()
        val h = minOf(maxSliceHeight, maxOf(256, (sourceWidth * 1.5f).toInt()))
        val out = ArrayList<IntRange>()
        var top = 0
        while (top < sourceHeight) {
            val bottom = minOf(sourceHeight, top + h)
            out += top until bottom
            top = bottom
        }
        return out
    }

    /** Indexes to preload around [current] (ahead first), limited to [count]. */
    fun preloadOrder(current: Int, total: Int, count: Int): List<Int> {
        if (total <= 0) return emptyList()
        val out = ArrayList<Int>()
        out += current.coerceIn(0, total - 1)
        for (i in 1..count) {
            if (current + i < total) out += current + i
        }
        if (current - 1 >= 0) out += current - 1
        return out
    }

    /** Key identifying a chapter for the saved reading position. */
    fun chapterKey(pageUrl: String): String {
        val u = pageUrl.substringBefore('#').trim()
        val uri = runCatching { URI(u) }.getOrNull() ?: return u.trimEnd('/')
        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return u.trimEnd('/')
        val path = (uri.rawPath ?: "").trimEnd('/')
        val query = uri.rawQuery?.split('&')
            ?.filter { p -> val k = p.substringBefore('=').lowercase(); !k.startsWith("utm_") && k !in setOf("fbclid", "gclid", "ref", "page", "p") }
            ?.sorted()?.joinToString("&")
        return host + path + (if (query.isNullOrEmpty()) "" else "?$query")
    }

    /** Clamps a saved position to the current number of images. */
    fun restoreIndex(savedIndex: Int?, savedCount: Int?, total: Int): Int {
        if (savedIndex == null || total <= 0) return 0
        if (savedCount != null && savedCount > 0 && savedCount != total && savedIndex >= total) return total - 1
        return savedIndex.coerceIn(0, total - 1)
    }

    private val imageExt = Regex("\\.(jpe?g|png|webp|gif|bmp|heic|heif|avif)$", RegexOption.IGNORE_CASE)
    fun looksLikeImageName(name: String) = imageExt.containsMatchIn(name)

    /** Tri « naturel » : page2 avant page10. */
    fun naturalCompare(a: String, b: String): Int {
        val ra = Regex("\\d+|\\D+").findAll(a.lowercase()).map { it.value }.toList()
        val rb = Regex("\\d+|\\D+").findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(ra.size, rb.size)) {
            val x = ra[i]; val y = rb[i]
            val c = if (x[0].isDigit() && y[0].isDigit()) {
                val nx = x.trimStart('0'); val ny = y.trimStart('0')
                if (nx.length != ny.length) nx.length - ny.length else nx.compareTo(ny)
            } else x.compareTo(y)
            if (c != 0) return c
        }
        return ra.size - rb.size
    }
}
