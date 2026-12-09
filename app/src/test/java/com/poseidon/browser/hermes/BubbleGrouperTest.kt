package com.poseidon.browser.hermes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleGrouperTest {
    private fun h(text: String, l: Int, t: Int, r: Int, b: Int) = OcrLine(text, Box(l, t, r, b))
    private fun v(text: String, l: Int, t: Int, r: Int, b: Int) = OcrLine(text, Box(l, t, r, b), vertical = true)

    @Test fun stackedLinesFormOneBubble() {
        val lines = listOf(h("HELLO THERE,", 100, 100, 300, 130), h("HOW ARE", 120, 136, 280, 166), h("YOU?", 160, 172, 240, 202))
        val g = BubbleGrouper.group(lines, rightToLeft = false)
        assertEquals(1, g.size)
        assertEquals("HELLO THERE, HOW ARE YOU?", BubbleGrouper.joinText(g[0]))
    }

    @Test fun distantBubblesStaySeparateAndOrderLtr() {
        val a = h("LEFT", 50, 100, 150, 130)
        val b = h("RIGHT", 600, 110, 720, 140)
        val c = h("BOTTOM", 300, 900, 450, 930)
        val g = BubbleGrouper.group(listOf(c, b, a), rightToLeft = false)
        assertEquals(listOf("LEFT", "RIGHT", "BOTTOM"), g.map { it[0].text })
    }

    @Test fun mangaOrderIsRightToLeft() {
        val a = h("LEFT", 50, 100, 150, 130)
        val b = h("RIGHT", 600, 110, 720, 140)
        val g = BubbleGrouper.group(listOf(a, b), rightToLeft = true)
        assertEquals(listOf("RIGHT", "LEFT"), g.map { it[0].text })
    }

    @Test fun verticalJapaneseColumnsReadRightToLeft() {
        // deux colonnes d'une même bulle : la colonne de droite se lit en premier
        val right = v("こんにちは", 300, 100, 330, 260)
        val left = v("元気ですか", 262, 100, 292, 250)
        val g = BubbleGrouper.group(listOf(left, right), rightToLeft = true)
        assertEquals(1, g.size)
        assertEquals("こんにちは元気ですか", BubbleGrouper.joinText(g[0]))
    }

    @Test fun verticalDetection() {
        assertTrue(BubbleGrouper.isVertical("こんにちは", Box(0, 0, 30, 160)))
        assertFalse(BubbleGrouper.isVertical("HELLO", Box(0, 0, 160, 30)))
    }

    @Test fun differentSizesAreNotMerged() {
        val small = h("small text", 100, 100, 220, 120)
        val big = h("BOOM", 100, 126, 400, 226)
        assertEquals(2, BubbleGrouper.group(listOf(small, big), false).size)
    }

    @Test fun hyphenationIsJoined() {
        val g = listOf(h("incred-", 0, 0, 100, 20), h("ible", 0, 24, 60, 44))
        assertEquals("incredible", BubbleGrouper.joinText(g))
    }

    @Test fun sfxHeuristic() {
        assertTrue(BubbleGrouper.looksLikeSfx(90, 30, inBubble = false, text = "BOOM"))
        assertFalse(BubbleGrouper.looksLikeSfx(60, 30, inBubble = true, text = "BOOM"))
        assertTrue(BubbleGrouper.looksLikeSfx(90, 30, inBubble = true, text = "BOOM"))
        assertFalse(BubbleGrouper.looksLikeSfx(30, 30, inBubble = false, text = "Meanwhile, at the castle"))
    }

    @Test fun punctuationOnlyIsNotTranslatable() {
        assertFalse(BubbleGrouper.isTranslatable("...!?"))
        assertTrue(BubbleGrouper.isTranslatable("え？"))
    }
}
