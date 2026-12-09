package com.poseidon.browser.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageDetectionTest {
    private fun page(n: Int, w: Int = 800, h: Int = 1200, group: String = "DIV#reader.") =
        ImageCandidate("https://cdn.example.com/ch1/$n.jpg", w, h, inReader = true, groupKey = group)

    @Test fun keepsChapterPagesInDocumentOrder() {
        val all = listOf(
            ImageCandidate("https://example.com/logo.png", 180, 60, adHint = true, groupKey = "HEADER#."),
            page(1), page(2), page(3),
            ImageCandidate("https://example.com/avatar.jpg", 64, 64, groupKey = "DIV#comments.")
        )
        val r = ImageDetection.chapterImages(all)
        assertEquals(listOf(1, 2, 3).map { "https://cdn.example.com/ch1/$it.jpg" }, r.map { it.url })
    }

    @Test fun dropsSmallImagesAndIcons() {
        val all = listOf(page(1), ImageCandidate("https://x.com/icon.png", 32, 32, inReader = true, groupKey = "DIV#reader."), page(2))
        assertEquals(2, ImageDetection.chapterImages(all).size)
        assertFalse(ImageDetection.isLargeEnough(ImageCandidate("u", 1200, 100)))
        assertTrue(ImageDetection.isLargeEnough(ImageCandidate("u", 720, 5000)))
    }

    @Test fun dropsAdsByHintAndByHost() {
        val ad = ImageCandidate("https://ads.badhost.com/banner.jpg", 728, 400, adHint = true, groupKey = "DIV#reader.")
        val hosted = ImageCandidate("https://tracker.evil.net/p.jpg", 800, 1200, inReader = true, groupKey = "DIV#reader.")
        val r = ImageDetection.chapterImages(listOf(page(1), ad, hosted, page(2))) { it.contains("evil.net") }
        assertEquals(2, r.size)
        assertTrue(r.none { it.url.contains("badhost") || it.url.contains("evil") })
    }

    @Test fun keepsLazyImagesWithUnknownSize() {
        val lazy = (1..4).map { ImageCandidate("https://cdn.example.com/$it.webp", lazy = true, groupKey = "DIV#chapter.") }
        assertEquals(4, ImageDetection.chapterImages(lazy).size)
        // Une image sans taille connue, ni paresseuse ni dans un lecteur, est ignorée.
        assertEquals(0, ImageDetection.chapterImages(listOf(ImageCandidate("https://a.com/x.jpg"))).size)
    }

    @Test fun deduplicatesAndRejectsUnsupportedSchemes() {
        val all = listOf(page(1), page(1), ImageCandidate("blob:https://a.com/123", 800, 1200, inReader = true),
            ImageCandidate("data:image/gif;base64,R0lGOD", 800, 1200, inReader = true), page(2))
        assertEquals(2, ImageDetection.chapterImages(all).size)
        assertFalse(ImageDetection.isSupportedUrl("javascript:alert(1)"))
    }

    @Test fun rejectsPlaceholders() {
        val all = listOf(ImageCandidate("https://a.com/img/loading.gif", 800, 1200, inReader = true), page(1), page(2))
        assertEquals(2, ImageDetection.chapterImages(all).size)
    }

    @Test fun keepsMainGroupOnly() {
        val chapter = (1..5).map { page(it, group = "DIV#reader-area.") }
        val related = (1..3).map { ImageCandidate("https://example.com/cover$it.jpg", 300, 420, groupKey = "DIV#related.") }
        val r = ImageDetection.chapterImages(related + chapter)
        assertEquals(5, r.size)
        assertTrue(r.all { it.groupKey == "DIV#reader-area." })
    }

    @Test fun indexOfIgnoresSchemeAndFragment() {
        val list = listOf(page(1), page(2))
        assertEquals(1, ImageDetection.indexOf(list, "http://cdn.example.com/ch1/2.jpg#x"))
        assertEquals(-1, ImageDetection.indexOf(list, "https://cdn.example.com/other.jpg"))
    }

    @Test fun webtoonDetection() {
        assertTrue(ImageDetection.looksLikeWebtoon(listOf(page(1, 800, 8000), page(2, 800, 9000))))
        assertFalse(ImageDetection.looksLikeWebtoon(listOf(page(1), page(2))))
    }
}
