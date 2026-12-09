package com.poseidon.browser.hermes

/**
 * Nettoyage local des pixels d'encre : chaque pixel masqué reçoit la moyenne de ses voisins non masqués,
 * en progressant du bord du masque vers l'intérieur (« pelure d'oignon »). Le résultat ne contient que
 * les pixels masqués (les autres sont transparents) : l'image d'origine reste visible partout ailleurs.
 */
object Inpaint {
    fun fill(argb: IntArray, w: Int, h: Int, mask: BooleanArray, maxPasses: Int = 64): IntArray {
        val out = IntArray(w * h) // transparent
        val known = BooleanArray(w * h) { !mask[it] }
        val color = argb.copyOf()
        var remaining = mask.count { it }
        var pass = 0
        val next = ArrayList<Int>()
        while (remaining > 0 && pass < maxPasses) {
            next.clear()
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                if (known[i]) continue
                var r = 0; var g = 0; var b = 0; var n = 0
                for (dy in -1..1) {
                    val yy = y + dy; if (yy < 0 || yy >= h) continue
                    for (dx in -1..1) {
                        val xx = x + dx; if (xx < 0 || xx >= w || (dx == 0 && dy == 0)) continue
                        val j = yy * w + xx
                        if (!known[j]) continue
                        val c = color[j]
                        r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF; n++
                    }
                }
                if (n >= 2 || (n == 1 && pass > 4)) {
                    color[i] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
                    next += i
                }
            }
            if (next.isEmpty()) break
            for (i in next) { known[i] = true }
            remaining -= next.size
            pass++
        }
        // pixels jamais atteints (masque couvrant toute la zone) : couleur moyenne des pixels connus d'origine
        if (remaining > 0) {
            var r = 0L; var g = 0L; var b = 0L; var n = 0L
            for (i in argb.indices) if (!mask[i]) { val c = argb[i]; r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF; n++ }
            val fallback = if (n == 0L) -1 else (0xFF shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
            for (i in color.indices) if (!known[i]) color[i] = fallback
        }
        for (i in out.indices) if (mask[i]) out[i] = color[i]
        return out
    }

    fun luminance(c: Int): Int {
        val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }
}
