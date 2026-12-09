package com.poseidon.browser.ariane

import com.poseidon.browser.ariane.ArianeDetector.PageKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArianeTest {
    @Test fun chapterSegment() {
        val a = ArianeDetector.analyze("https://site.example/manga/one-piece/chapter-1050/")
        assertEquals(PageKind.CHAPTER, a.kind)
        assertEquals("onepiece", a.seriesSlug)
        assertEquals("https://site.example/manga/one-piece/", a.derivedSummaryUrl)
    }

    @Test fun frenchChapitre() {
        val a = ArianeDetector.analyze("https://scan.example/manga/solo-leveling/chapitre-12")
        assertEquals(PageKind.CHAPTER, a.kind)
        assertEquals("sololeveling", a.seriesSlug)
    }

    @Test fun chapterWordThenNumber() {
        val a = ArianeDetector.analyze("https://x.example/series/tower-of-god/chapter/45")
        assertEquals(PageKind.CHAPTER, a.kind)
        assertEquals("towerofgod", a.seriesSlug)
        assertEquals("https://x.example/series/tower-of-god/", a.derivedSummaryUrl)
    }

    @Test fun inlineChapterSlug() {
        val a = ArianeDetector.analyze("https://read.example/one-piece-chapter-1050/")
        assertEquals(PageKind.CHAPTER, a.kind)
        assertEquals("onepiece", a.seriesSlug)
        assertNull(a.derivedSummaryUrl) // on ne devine pas une adresse inexistante
    }

    @Test fun numericAfterSeries() {
        val a = ArianeDetector.analyze("https://x.example/manga/berserk/375")
        assertEquals(PageKind.CHAPTER, a.kind)
        assertEquals("berserk", a.seriesSlug)
    }

    @Test fun queryChapter() {
        val a = ArianeDetector.analyze("https://x.example/read/naruto?chapter=12")
        assertEquals(PageKind.CHAPTER, a.kind)
    }

    @Test fun uuidChapter() {
        val a = ArianeDetector.analyze("https://mangadex.org/chapter/0a1b2c3d-1111-2222-3333-444455556666/1")
        assertEquals(PageKind.CHAPTER, a.kind)
        assertNull(a.seriesSlug)
    }

    @Test fun summaryByLinkCount() {
        val a = ArianeDetector.analyze("https://site.example/manga/one-piece/", chapterLinkCount = 40)
        assertEquals(PageKind.SUMMARY, a.kind)
        assertEquals("onepiece", a.seriesSlug)
        assertEquals(PageKind.UNKNOWN, ArianeDetector.analyze("https://site.example/manga/one-piece/", 2).kind)
    }

    @Test fun ordinaryPagesAreNotChapters() {
        listOf(
            "https://news.example/2024/05/article-title",
            "https://shop.example/product/12345",
            "https://www.youtube.com/watch?v=abc",
            "https://example.com/"
        ).forEach { assertEquals(it, PageKind.UNKNOWN, ArianeDetector.analyze(it).kind) }
    }

    @Test fun seriesMatching() {
        assertTrue(ArianeDetector.sameSeries("onepiece", "onepiececolored"))
        assertTrue(!ArianeDetector.sameSeries("one", "onepiece"))
        assertEquals("sololeveling", ArianeDetector.normalize("solo-leveling-0a1b2c3d"))
    }

    @Test fun resolverPriorities() {
        val url = "https://site.example/manga/one-piece/chapter-3/"
        val a = ArianeDetector.analyze(url)
        val tab = ArianeResolver.TabMemory("site.example", "onepiece", "https://site.example/manga/one-piece/?tab", "Tab")
        val learned = ArianeResolver.Saved("site.example", "onepiece", "https://site.example/manga/one-piece/learned", "L", false)
        val manual = ArianeResolver.Saved("site.example", "onepiece", "https://site.example/manga/one-piece/manual", "M", true)
        assertEquals(ArianeResolver.Source.MANUAL, ArianeResolver.resolve(url, a, listOf(learned, manual), tab)?.source)
        assertEquals(ArianeResolver.Source.LEARNED, ArianeResolver.resolve(url, a, listOf(learned), tab)?.source)
        assertEquals(ArianeResolver.Source.TAB, ArianeResolver.resolve(url, a, emptyList(), tab)?.source)
        assertEquals(ArianeResolver.Source.DERIVED, ArianeResolver.resolve(url, a, emptyList(), null)?.source)
        // Autre série : la mémoire de l'onglet n'est pas utilisée
        val other = ArianeResolver.TabMemory("site.example", "naruto", "https://site.example/manga/naruto/", "N")
        assertEquals(ArianeResolver.Source.DERIVED, ArianeResolver.resolve(url, a, emptyList(), other)?.source)
        // Sur le sommaire lui-même : pas de bouton
        val summary = "https://site.example/manga/one-piece/"
        assertNull(ArianeResolver.resolve(summary, ArianeDetector.analyze(summary, 30), emptyList(), null))
    }
}
