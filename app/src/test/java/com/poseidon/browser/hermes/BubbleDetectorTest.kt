package com.poseidon.browser.hermes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleDetectorTest {
    /** Page grise (120) avec une bulle blanche elliptique fermée par un trait noir et du « texte » noir au centre. */
    private fun page(closed: Boolean): GrayImage {
        val w = 400; val h = 300
        val px = IntArray(w * h) { 120 }
        val cx = 200.0; val cy = 150.0; val rx = 120.0; val ry = 80.0
        for (y in 0 until h) for (x in 0 until w) {
            val d = ((x - cx) / rx).let { it * it } + ((y - cy) / ry).let { it * it }
            if (d <= 1.0) px[y * w + x] = 250
            if (closed && d in 1.0..1.12) px[y * w + x] = 10
        }
        if (!closed) for (y in 0 until h) for (x in 0 until w) if (px[y * w + x] == 120) px[y * w + x] = 245
        for (y in 140..160) for (x in 150..250) if ((x / 4) % 2 == 0) px[y * w + x] = 0
        return GrayImage(w, h, px)
    }

    @Test fun closedBubbleIsFound() {
        val r = BubbleDetector.detect(page(true), Box(150, 140, 251, 161), 1f, BubbleDetector.WindowEdges(false, false, false, false))
        val b = assertNotNull(r.bubble).let { r.bubble!! }
        assertTrue("left ${b.left}", b.left in 75..95)
        assertTrue("right ${b.right}", b.right in 305..325)
        assertTrue("top ${b.top}", b.top in 65..80)
        assertTrue("bottom ${b.bottom}", b.bottom in 220..235)
        assertTrue(r.spans.isNotEmpty())
        // la rangée centrale est plus large que la rangée du haut (forme elliptique respectée)
        val mid = r.spans.first { it.y == 150 }
        val top = r.spans.first { it.y == b.top + 3 }
        assertTrue(mid.width > top.width)
    }

    @Test fun openAreaIsNotABubble() {
        val r = BubbleDetector.detect(page(false), Box(150, 140, 251, 161), 1f, BubbleDetector.WindowEdges(false, false, false, false))
        assertNull(r.bubble)
    }

    @Test fun inkMaskCoversOnlyDarkPixelsPlusDilation() {
        val w = 10; val h = 1
        val lum = IntArray(w) { if (it == 5) 0 else 250 }
        val m = BubbleDetector.inkMask(lum, w, h, 250, dilate = 1)
        assertEquals(listOf(4, 5, 6), m.indices.filter { m[it] })
    }
}
