package com.poseidon.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlInputTest {
    private val e = SearchEngine.DUCKDUCKGO
    @Test fun urls() {
        assertEquals("https://example.com", UrlInput.toUrl("example.com", e))
        assertEquals("https://mangadex.org/title/abc", UrlInput.toUrl("mangadex.org/title/abc", e))
        assertEquals("http://site.example", UrlInput.toUrl("http://site.example", e))
        assertEquals("http://192.168.1.1:8080", UrlInput.toUrl("192.168.1.1:8080", e))
    }

    @Test fun searches() {
        assertTrue(UrlInput.toUrl("one piece chapitre 1100", e).startsWith("https://duckduckgo.com/?q=one+piece"))
        assertTrue(UrlInput.toUrl("manga", e).startsWith("https://duckduckgo.com/?q=manga"))
        assertTrue(UrlInput.toUrl("javascript:alert(1)", e).startsWith("https://duckduckgo.com/"))
        assertTrue(UrlInput.toUrl("solo leveling", SearchEngine.GOOGLE).startsWith("https://www.google.com/search?q="))
    }
}
