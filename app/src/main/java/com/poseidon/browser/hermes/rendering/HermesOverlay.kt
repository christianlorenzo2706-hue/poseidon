package com.poseidon.browser.hermes.rendering

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.poseidon.browser.hermes.RenderedBubble

/**
 * Calque de traduction d'une page, dessiné par-dessus l'image d'origine (qui n'est jamais modifiée) :
 *  1. le nettoyage des seuls pixels d'encre du texte d'origine (images transparentes ailleurs) ;
 *  2. le texte traduit, mis en page dans la forme de la bulle, avec un liseré pour la lisibilité.
 * Une bulle dont la traduction ne tient pas n'est pas nettoyée : une pastille « T » s'affiche et
 * un appui ouvre la traduction complète. Les coordonnées sont celles de l'image d'origine : le calque
 * suit le zoom et le déplacement sans aucune nouvelle analyse.
 */
class HermesOverlay(val key: String, val bubbles: List<RenderedBubble>) {
    private val patches = HashMap<Int, Bitmap>()
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val halo = Paint(text).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val badge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE61FC8C2.toInt() }
    private val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00201F.toInt(); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
    }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    @Volatile var released = false
        private set

    /** Charge les images de nettoyage (hors fil principal). */
    fun loadPatches() {
        for (b in bubbles) {
            val f = b.patchFile ?: continue
            if (!b.fit.fits) continue
            BitmapFactory.decodeFile(f)?.let { synchronized(patches) { patches[b.groupId] = it } }
        }
    }

    fun badgeRect(b: RenderedBubble, pageWidth: Int): RectF {
        val r = maxOf(14f, minOf(pageWidth, 1400) * 0.022f)
        val area = b.bubble ?: b.textBox
        val cx = area.right - r * 0.6f; val cy = area.top + r * 0.6f
        return RectF(cx - r, cy - r, cx + r, cy + r)
    }

    /** Bulle dont la pastille (traduction non affichable dans la bulle) se trouve en ([sx], [sy]). */
    fun popupAt(sx: Float, sy: Float, pageWidth: Int): RenderedBubble? =
        bubbles.firstOrNull { !it.fit.fits && badgeRect(it, pageWidth).apply { inset(-it.fit.size, -it.fit.size) }.contains(sx, sy) }

    /** Dessine le calque ; le canevas doit être en coordonnées de l'image d'origine. */
    fun draw(canvas: Canvas, pageWidth: Int, clipTop: Float = Float.NEGATIVE_INFINITY, clipBottom: Float = Float.POSITIVE_INFINITY) {
        if (released) return
        for (b in bubbles) {
            val area = b.bubble ?: b.textBox
            if (area.bottom < clipTop || area.top > clipBottom) continue
            if (!b.fit.fits) {
                val r = badgeRect(b, pageWidth)
                canvas.drawOval(r, badge)
                badgeText.textSize = r.height() * 0.62f
                canvas.drawText("T", r.centerX(), r.centerY() + badgeText.textSize * 0.36f, badgeText)
                continue
            }
            val p = synchronized(patches) { patches[b.groupId] }
            val pb = b.patchBox
            if (p != null && pb != null && !p.isRecycled) {
                canvas.drawBitmap(p, null, RectF(pb.left.toFloat(), pb.top.toFloat(), pb.right.toFloat(), pb.bottom.toFloat()), bitmapPaint)
            }
            text.textSize = b.fit.size
            text.color = b.textColor
            halo.textSize = b.fit.size
            halo.color = b.haloColor
            halo.strokeWidth = (b.fit.size * 0.16f).coerceAtLeast(2f)
            val fm = text.fontMetrics
            for (l in b.fit.lines) {
                val baseline = l.top + (b.fit.lineHeight - (fm.descent - fm.ascent)) / 2f - fm.ascent
                canvas.drawText(l.text, l.centerX, baseline, halo)
                canvas.drawText(l.text, l.centerX, baseline, text)
            }
        }
    }

    fun release() {
        released = true
        synchronized(patches) { patches.values.forEach { it.recycle() }; patches.clear() }
    }
}
