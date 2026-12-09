package com.poseidon.browser.hermes

import kotlin.math.max
import kotlin.math.min

/** Rectangle en pixels de l'image d'origine (indépendant d'Android, testable). */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2f
    val centerY get() = (top + bottom) / 2f
    val area get() = width.toLong() * height

    fun union(o: Box) = Box(min(left, o.left), min(top, o.top), max(right, o.right), max(bottom, o.bottom))
    fun intersects(o: Box) = left < o.right && o.left < right && top < o.bottom && o.top < bottom
    fun contains(x: Float, y: Float) = x >= left && x < right && y >= top && y < bottom
    fun inflate(dx: Int, dy: Int) = Box(left - dx, top - dy, right + dx, bottom + dy)
    fun clamp(w: Int, h: Int) = Box(left.coerceIn(0, w), top.coerceIn(0, h), right.coerceIn(0, w), bottom.coerceIn(0, h))
    fun offset(dx: Int, dy: Int) = Box(left + dx, top + dy, right + dx, bottom + dy)
    fun scale(f: Float) = Box((left * f).toInt(), (top * f).toInt(), (right * f).toInt(), (bottom * f).toInt())
    /** Recouvrement vertical, en fraction de la plus petite hauteur. */
    fun verticalOverlap(o: Box): Float {
        val ov = min(bottom, o.bottom) - max(top, o.top)
        return if (ov <= 0) 0f else ov.toFloat() / min(height, o.height).coerceAtLeast(1)
    }
    fun horizontalOverlap(o: Box): Float {
        val ov = min(right, o.right) - max(left, o.left)
        return if (ov <= 0) 0f else ov.toFloat() / min(width, o.width).coerceAtLeast(1)
    }

    companion object {
        fun unionOf(boxes: List<Box>): Box = boxes.reduce { a, b -> a.union(b) }
    }
}

/** Ligne reconnue par l'OCR. [vertical] : colonne de texte japonais / chinois écrite de haut en bas. */
data class OcrLine(val text: String, val box: Box, val confidence: Float = 1f, val vertical: Boolean = false) {
    /** Taille approximative d'un caractère : hauteur d'une ligne horizontale, largeur d'une colonne verticale. */
    val charSize: Int get() = if (vertical) box.width else box.height
}

/** Intervalle horizontal disponible sur une rangée de pixels de la bulle. */
data class Span(val y: Int, val x0: Int, val x1: Int) { val width get() = x1 - x0 }

/**
 * Un groupe de texte (une bulle) : lignes dans l'ordre de lecture, zone du texte, contour de la bulle
 * détecté (ou null si le texte n'est pas dans une bulle fermée), et sa forme intérieure par rangées.
 */
data class TextGroup(
    val id: Int,
    val lines: List<OcrLine>,
    val textBox: Box,
    val vertical: Boolean,
    val text: String,
    val bubble: Box? = null,
    val spans: List<Span> = emptyList(),
    /** Grand texte stylisé hors bulle (onomatopée dessinée) : ignoré par défaut. */
    val sfx: Boolean = false,
    /** Couleur de fond relevée autour du texte (ARGB), pour le nettoyage et le choix de la couleur du texte. */
    val background: Int = -1
) {
    val inBubble get() = bubble != null
}
