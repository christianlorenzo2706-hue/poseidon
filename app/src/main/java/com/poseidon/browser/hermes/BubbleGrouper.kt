package com.poseidon.browser.hermes

import kotlin.math.max
import kotlin.math.min

/**
 * Regroupe les lignes OCR en bulles et les ordonne dans le sens de lecture.
 * - Japonais vertical : colonnes lues de droite à gauche, chacune de haut en bas.
 * - Horizontal : lignes de haut en bas.
 * - Ordre des bulles : rangées de haut en bas ; dans une rangée, de droite à gauche si [rightToLeft]
 *   (manga), sinon de gauche à droite (comics, webtoons).
 */
object BubbleGrouper {

    /** Une ligne est verticale si sa boîte est nettement plus haute que large et contient au moins 2 caractères. */
    fun isVertical(text: String, box: Box): Boolean {
        val n = text.count { !it.isWhitespace() }
        return n >= 2 && box.height > box.width * 1.5f || (n == 1 && box.height > box.width * 2.2f)
    }

    fun group(lines: List<OcrLine>, rightToLeft: Boolean): List<List<OcrLine>> {
        val clean = lines.filter { it.text.isNotBlank() && it.box.width > 0 && it.box.height > 0 }
        if (clean.isEmpty()) return emptyList()
        val parent = IntArray(clean.size) { it }
        fun find(i: Int): Int { var x = i; while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x] }; return x }
        fun join(a: Int, b: Int) { val ra = find(a); val rb = find(b); if (ra != rb) parent[max(ra, rb)] = min(ra, rb) }
        for (i in clean.indices) for (j in i + 1 until clean.size) {
            if (neighbours(clean[i], clean[j])) join(i, j)
        }
        val groups = clean.indices.groupBy { find(it) }.values.map { idx -> sortLines(idx.map { clean[it] }) }
        return orderGroups(groups, rightToLeft)
    }

    /** Deux lignes appartiennent à la même bulle si elles sont de même orientation, de taille voisine et proches. */
    fun neighbours(a: OcrLine, b: OcrLine): Boolean {
        if (a.vertical != b.vertical) return false
        val ca = a.charSize.coerceAtLeast(1); val cb = b.charSize.coerceAtLeast(1)
        if (max(ca, cb).toFloat() / min(ca, cb) > 1.8f) return false
        val cs = (ca + cb) / 2
        return if (!a.vertical) {
            // lignes empilées : petit écart vertical et recouvrement horizontal (texte centré dans la bulle)
            val gap = max(a.box.top, b.box.top) - min(a.box.bottom, b.box.bottom)
            gap <= cs * 0.9f && (a.box.horizontalOverlap(b.box) > 0.2f ||
                kotlin.math.abs(a.box.centerX - b.box.centerX) < cs * 2f)
        } else {
            val gap = max(a.box.left, b.box.left) - min(a.box.right, b.box.right)
            gap <= cs * 0.9f && a.box.verticalOverlap(b.box) > 0.2f
        }
    }

    fun sortLines(lines: List<OcrLine>): List<OcrLine> =
        if (lines.firstOrNull()?.vertical == true) lines.sortedWith(compareByDescending<OcrLine> { it.box.centerX }.thenBy { it.box.top })
        else lines.sortedWith(compareBy<OcrLine> { it.box.top }.thenBy { it.box.left })

    fun orderGroups(groups: List<List<OcrLine>>, rightToLeft: Boolean): List<List<OcrLine>> {
        val withBox = groups.map { it to Box.unionOf(it.map { l -> l.box }) }.sortedBy { it.second.top }
        // rangées : un groupe rejoint la rangée courante s'il la recouvre verticalement de plus de 40 %
        val rows = mutableListOf<MutableList<Pair<List<OcrLine>, Box>>>()
        for (g in withBox) {
            val row = rows.lastOrNull()
            if (row != null && row.any { it.second.verticalOverlap(g.second) > 0.4f }) row += g else rows += mutableListOf(g)
        }
        return rows.flatMap { row ->
            if (rightToLeft) row.sortedByDescending { it.second.centerX } else row.sortedBy { it.second.centerX }
        }.map { it.first }
    }

    private fun isCjk(c: Char): Boolean {
        val b = Character.UnicodeBlock.of(c)
        return b == Character.UnicodeBlock.HIRAGANA || b == Character.UnicodeBlock.KATAKANA ||
            b == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS || b == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION ||
            b == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS || b == Character.UnicodeBlock.KATAKANA_PHONETIC_EXTENSIONS
    }

    /** Recolle les lignes d'une bulle : sans espace pour le japonais / chinois, avec gestion des césures latines. */
    fun joinText(lines: List<OcrLine>): String {
        val sb = StringBuilder()
        for (l in lines) {
            val t = l.text.trim()
            if (t.isEmpty()) continue
            if (sb.isEmpty()) { sb.append(t); continue }
            val last = sb.last()
            when {
                isCjk(last) || isCjk(t.first()) -> { sb.append(t) }
                last == '-' && sb.length >= 2 && sb[sb.length - 2].isLetter() && t.first().isLowerCase() -> { sb.setLength(sb.length - 1); sb.append(t) }
                else -> { sb.append(' ').append(t) }
            }
        }
        return sb.toString()
    }

    /** Le texte ne contient-il que des signes (« ... », « !? ») sans rien à traduire ? */
    fun isTranslatable(text: String): Boolean = text.count { it.isLetter() } >= 1

    /**
     * Onomatopées / texte dessiné : groupe hors bulle dont les caractères sont nettement plus grands
     * que la médiane de la page, ou mot isolé très court hors bulle en grands caractères.
     */
    fun looksLikeSfx(groupCharSize: Int, medianCharSize: Int, inBubble: Boolean, text: String): Boolean {
        if (medianCharSize <= 0) return false
        val ratio = groupCharSize.toFloat() / medianCharSize
        // très grands caractères : onomatopée même si une zone fermée l'entoure
        if (inBubble) return ratio >= 2.4f
        val letters = text.count { it.isLetter() }
        return ratio >= 1.8f || (ratio >= 1.3f && letters <= 4)
    }
}
