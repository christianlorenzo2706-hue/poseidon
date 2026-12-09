package com.poseidon.browser.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ReaderMathTest {
    @Test fun chapterKeyNormalisation() {
        val a = ReaderMath.chapterKey("https://www.Example.com/manga/one-piece/chapter-1100/?utm_source=x&fbclid=1#page5")
        val b = ReaderMath.chapterKey("https://example.com/manga/one-piece/chapter-1100")
        assertEquals(b, a)
        assertEquals("example.com/read?ch=12&id=3", ReaderMath.chapterKey("https://example.com/read?id=3&ch=12&page=4"))
        assertNotEquals(ReaderMath.chapterKey("https://a.com/ch/1"), ReaderMath.chapterKey("https://a.com/ch/2"))
    }

    @Test fun restoreIndexIsClamped() {
        assertEquals(0, ReaderMath.restoreIndex(null, null, 10))
        assertEquals(4, ReaderMath.restoreIndex(4, 10, 10))
        assertEquals(9, ReaderMath.restoreIndex(15, 20, 10))
        assertEquals(0, ReaderMath.restoreIndex(3, 10, 0))
    }

    @Test fun fitScale() {
        // Page normale 800×1200 sur écran 1080×2280 : page entière = limitée par la largeur.
        assertEquals(1.35f, ReaderMath.fitScale(FitMode.PAGE, 1080, 2280, 800, 1200), 0.001f)
        assertEquals(1.9f, ReaderMath.fitScale(FitMode.HEIGHT, 1080, 2280, 800, 1200), 0.001f)
        // Double page en paysage dans un écran portrait : page entière = limitée par la largeur.
        assertEquals(0.675f, ReaderMath.fitScale(FitMode.AUTO, 1080, 2280, 1600, 1200), 0.001f)
        // Bande webtoon : automatique = largeur.
        assertEquals(1.35f, ReaderMath.fitScale(FitMode.AUTO, 1080, 2280, 800, 12000), 0.001f)
        assertEquals(1f, ReaderMath.fitScale(FitMode.AUTO, 0, 0, 800, 1200), 0f)
    }

    @Test fun sampleSize() {
        assertEquals(1, ReaderMath.sampleSizeFor(800, 1080))
        assertEquals(1, ReaderMath.sampleSizeFor(1600, 1080))
        assertEquals(2, ReaderMath.sampleSizeFor(2400, 1080))
        assertEquals(4, ReaderMath.sampleSizeFor(5000, 1080))
    }

    @Test fun slicesCoverWholeImage() {
        val s = ReaderMath.slices(800, 30_000)
        assertEquals(0, s.first().first)
        assertEquals(29_999, s.last().last)
        for (i in 1 until s.size) assertEquals(s[i - 1].last + 1, s[i].first)
        assert(s.all { it.count() <= 2048 })
        assertEquals(1, ReaderMath.slices(800, 900).size)
    }

    @Test fun preloadOrderIsLimited() {
        assertEquals(listOf(5, 6, 7, 4), ReaderMath.preloadOrder(5, 20, 2))
        assertEquals(listOf(19, 18), ReaderMath.preloadOrder(19, 20, 2))
        assertEquals(listOf(0), ReaderMath.preloadOrder(0, 1, 3))
    }
}
