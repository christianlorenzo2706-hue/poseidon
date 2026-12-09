package com.poseidon.browser.hermes

/** Image en niveaux de gris (0 = noir, 255 = blanc), indépendante d'Android. */
class GrayImage(val width: Int, val height: Int, val px: IntArray) {
    operator fun get(x: Int, y: Int) = px[y * width + x]
}

/**
 * Détection du contour d'une bulle par remplissage (flood fill) à partir de la zone de texte.
 * L'image est une version réduite de l'original ([scale] = taille réduite / taille d'origine) :
 * le résultat est renvoyé en coordonnées d'origine.
 *
 * Principe : la bulle est une zone claire fermée par un trait sombre. On remplit les pixels clairs
 * connexes à partir de la zone de texte ; si le remplissage « fuit » (dépasse une surface plausible ou
 * touche largement le bord), le texte n'est pas dans une bulle fermée.
 */
object BubbleDetector {

    data class Result(val bubble: Box?, val spans: List<Span>, val backgroundLum: Int)

    fun percentile(values: IntArray, p: Float): Int {
        if (values.isEmpty()) return 0
        val sorted = values.sortedArray()
        return sorted[((sorted.size - 1) * p).toInt().coerceIn(0, sorted.size - 1)]
    }

    /** Côtés de la fenêtre analysée qui coïncident avec le bord de la page (une bulle peut y être coupée). */
    data class WindowEdges(val left: Boolean = true, val top: Boolean = true, val right: Boolean = true, val bottom: Boolean = true)

    /**
     * [img] : fenêtre réduite autour du texte ; [textBox] en coordonnées d'origine relatives à la fenêtre ;
     * le résultat est relatif à la fenêtre, en coordonnées d'origine. Si le remplissage atteint un côté de la
     * fenêtre qui n'est pas un bord de page, la zone claire n'est pas fermée : ce n'est pas une bulle.
     */
    fun detect(img: GrayImage, textBox: Box, scale: Float, edges: WindowEdges = WindowEdges(), maxAreaFraction: Float = 0.85f): Result {
        val tb = textBox.scale(scale).clamp(img.width, img.height)
        if (tb.width <= 0 || tb.height <= 0) return Result(null, emptyList(), 255)
        val inside = IntArray(tb.width * tb.height)
        var k = 0
        for (y in tb.top until tb.bottom) for (x in tb.left until tb.right) inside[k++] = img[x, y]
        val bg = percentile(inside, 0.9f)
        // fond sombre : pas une bulle classique (texte sur décor ou cartouche noir)
        if (bg < 150) return Result(null, emptyList(), bg)
        val threshold = (bg - 40).coerceAtLeast(110)
        val w = img.width; val h = img.height
        val visited = BooleanArray(w * h)
        val stack = IntArray(w * h)
        var sp = 0
        for (y in tb.top until tb.bottom) for (x in tb.left until tb.right) {
            val i = y * w + x
            if (!visited[i] && img.px[i] >= threshold) { visited[i] = true; stack[sp++] = i }
        }
        val maxArea = (w.toLong() * h * maxAreaFraction).toInt()
        var area = 0
        var minX = tb.left; var maxX = tb.right - 1; var minY = tb.top; var maxY = tb.bottom - 1
        var leaked = false
        while (sp > 0) {
            val i = stack[--sp]
            area++
            if (area > maxArea) { leaked = true; break }
            val x = i % w; val y = i / w
            if (x < minX) minX = x; if (x > maxX) maxX = x; if (y < minY) minY = y; if (y > maxY) maxY = y
            if (x > 0) { val j = i - 1; if (!visited[j] && img.px[j] >= threshold) { visited[j] = true; stack[sp++] = j } }
            if (x < w - 1) { val j = i + 1; if (!visited[j] && img.px[j] >= threshold) { visited[j] = true; stack[sp++] = j } }
            if (y > 0) { val j = i - w; if (!visited[j] && img.px[j] >= threshold) { visited[j] = true; stack[sp++] = j } }
            if (y < h - 1) { val j = i + w; if (!visited[j] && img.px[j] >= threshold) { visited[j] = true; stack[sp++] = j } }
        }
        // fuite : surface trop grande, ou boîte démesurée par rapport au texte, ou bord de page touché sur un grand côté
        // la zone claire doit entourer le texte : une petite zone fermée (intérieur des lettres d'une
        // onomatopée blanche cernée de noir) n'est pas une bulle
        val fillW = (maxX - minX + 1).toFloat(); val fillH = (maxY - minY + 1).toFloat()
        val tooSmall = fillW < tb.width * 0.95f || fillH < tb.height * 0.95f || fillW * fillH < tb.width.toFloat() * tb.height * 1.3f
        val touchesOpenSide = (minX == 0 && !edges.left) || (maxX == w - 1 && !edges.right) ||
            (minY == 0 && !edges.top) || (maxY == h - 1 && !edges.bottom)
        if (leaked || tooSmall || touchesOpenSide || (minX == 0 && maxX == w - 1) || (minY == 0 && maxY == h - 1)) {
            return Result(null, emptyList(), bg)
        }
        // forme intérieure : pour chaque rangée, étendue entre le premier et le dernier pixel rempli
        val spans = ArrayList<Span>()
        val inv = 1f / scale
        for (y in minY..maxY) {
            var x0 = -1; var x1 = -1
            val row = y * w
            for (x in minX..maxX) if (visited[row + x]) { if (x0 < 0) x0 = x; x1 = x }
            if (x0 >= 0) spans += Span((y * inv).toInt(), (x0 * inv).toInt(), ((x1 + 1) * inv).toInt())
        }
        val bubble = Box((minX * inv).toInt(), (minY * inv).toInt(), ((maxX + 1) * inv).toInt(), ((maxY + 1) * inv).toInt())
        return Result(bubble, spans, bg)
    }

    /**
     * Masque des pixels d'encre du texte dans une zone : pixels nettement plus sombres que le fond
     * (ou plus clairs pour un texte clair sur fond sombre), dilatés de [dilate] pixels pour couvrir
     * l'anticrénelage. Seuls ces pixels sont repeints : jamais de grand rectangle opaque.
     */
    fun inkMask(lum: IntArray, w: Int, h: Int, bgLum: Int, delta: Int = 60, dilate: Int = 2): BooleanArray {
        val darkText = bgLum >= 128
        val base = BooleanArray(w * h) { i -> if (darkText) lum[i] < bgLum - delta else lum[i] > bgLum + delta }
        if (dilate <= 0) return base
        val out = BooleanArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            if (!base[y * w + x]) continue
            for (dy in -dilate..dilate) {
                val yy = y + dy; if (yy < 0 || yy >= h) continue
                for (dx in -dilate..dilate) {
                    val xx = x + dx; if (xx < 0 || xx >= w) continue
                    out[yy * w + xx] = true
                }
            }
        }
        return out
    }
}
