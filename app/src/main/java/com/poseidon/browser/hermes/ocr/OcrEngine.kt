package com.poseidon.browser.hermes.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.Build
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.poseidon.browser.hermes.Box
import com.poseidon.browser.hermes.BubbleGrouper
import com.poseidon.browser.hermes.OcrLine
import com.poseidon.browser.hermes.OcrScript
import com.poseidon.browser.reader.ImageInfo
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlin.coroutines.coroutineContext

/**
 * OCR local (ML Kit Text Recognition v2, modèles embarqués dans l'APK : aucun envoi, aucun service Google requis).
 * L'image est lue depuis le fichier d'origine du lecteur, jamais depuis le bitmap réduit affiché.
 * Les très grandes images (bandes webtoon) sont découpées en tuiles qui se chevauchent ; seule la
 * largeur peut être réduite (puissance de 2) si elle dépasse [maxWidth], pour borner la mémoire.
 */
class OcrEngine(private val maxWidth: Int, private val tileHeight: Int) {
    private val recognizers = HashMap<OcrScript, TextRecognizer>()

    private fun recognizer(s: OcrScript): TextRecognizer = synchronized(recognizers) {
        recognizers.getOrPut(s) {
            when (s) {
                OcrScript.LATIN -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                OcrScript.JAPANESE -> TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
                OcrScript.KOREAN -> TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
                OcrScript.CHINESE -> TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
            }
        }
    }

    /** Libère les modèles chargés en mémoire (Hermès désactivé, lecteur fermé, mémoire faible). */
    fun release() = synchronized(recognizers) {
        recognizers.values.forEach { runCatching { it.close() } }
        recognizers.clear()
    }

    fun sampleFor(width: Int): Int {
        var s = 1
        while (width / s > maxWidth) s *= 2
        return s
    }

    /** Reconnaît le texte de l'image entière, ou de [region] seulement (coordonnées d'origine). */
    @Suppress("DEPRECATION")
    suspend fun recognize(info: ImageInfo, script: OcrScript, region: Box? = null): List<OcrLine> {
        val full = Box(0, 0, info.width, info.height)
        val area = region?.clamp(info.width, info.height) ?: full
        if (area.width <= 0 || area.height <= 0) return emptyList()
        val sample = sampleFor(area.width)
        val decoder = try {
            if (Build.VERSION.SDK_INT >= 31) BitmapRegionDecoder.newInstance(info.file.path)
            else BitmapRegionDecoder.newInstance(info.file.path, false)
        } catch (_: Exception) { null }
        try {
            val out = ArrayList<OcrLine>()
            val th = (tileHeight * sample).coerceAtLeast(512)
            val overlap = (th / 8).coerceAtLeast(96)
            var top = area.top
            while (top < area.bottom) {
                coroutineContext.ensureActive()
                val bottom = minOf(area.bottom, top + th)
                val tile = Box(area.left, top, area.right, bottom)
                val bmp = decodeTile(info, decoder, tile, sample) ?: throw IllegalStateException("Image illisible pour l'OCR")
                val lines = try { run(bmp, script) } finally { bmp.recycle() }
                val coreTop = if (top == area.top) top else top + overlap / 2
                val coreBottom = if (bottom == area.bottom) bottom else bottom - overlap / 2
                for (l in lines) {
                    val b = Box(tile.left + l.box.left * sample, tile.top + l.box.top * sample, tile.left + l.box.right * sample, tile.top + l.box.bottom * sample)
                    // dans la zone de recouvrement, une ligne n'est gardée que par la tuile qui contient son centre
                    if (b.centerY < coreTop || b.centerY >= coreBottom) continue
                    out += l.copy(box = b)
                }
                if (bottom >= area.bottom) break
                top = bottom - overlap
            }
            return out
        } finally {
            decoder?.recycle()
        }
    }

    private fun decodeTile(info: ImageInfo, decoder: BitmapRegionDecoder?, tile: Box, sample: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        if (decoder != null) return synchronized(decoder) { decoder.decodeRegion(Rect(tile.left, tile.top, tile.right, tile.bottom), opts) }
        // format sans décodage par régions (GIF…) : image entière puis découpe
        val whole = BitmapFactory.decodeFile(info.file.path, opts) ?: return null
        if (tile.left == 0 && tile.top == 0 && tile.right >= info.width && tile.bottom >= info.height) return whole
        val c = Bitmap.createBitmap(whole, tile.left / sample, tile.top / sample,
            (tile.width / sample).coerceAtMost(whole.width - tile.left / sample), (tile.height / sample).coerceAtMost(whole.height - tile.top / sample))
        if (c !== whole) whole.recycle()
        return c
    }

    private suspend fun run(bmp: Bitmap, script: OcrScript): List<OcrLine> {
        val result = recognizer(script).process(InputImage.fromBitmap(bmp, 0)).await()
        val out = ArrayList<OcrLine>()
        for (block in result.textBlocks) for (line in block.lines) {
            val r = line.boundingBox ?: continue
            val text = line.text
            val box = Box(r.left, r.top, r.right, r.bottom)
            out += OcrLine(text, box, line.confidence, BubbleGrouper.isVertical(text, box))
        }
        return out
    }
}
