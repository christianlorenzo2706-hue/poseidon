package com.poseidon.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserAgentsTest {
    private val wv = "Mozilla/5.0 (Linux; Android 13; TECNO KG5k Build/TP1A.220624.014; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.39 Mobile Safari/537.36"

    @Test fun mobileUaLooksLikeChromeNotWebView() {
        val ua = UserAgents.mobile(wv)
        assertEquals("Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36", ua)
        assertFalse(ua.contains("; wv"))
        assertFalse(ua.contains("Version/4.0"))
        assertTrue(ua.contains("Mobile Safari"))
    }

    @Test fun desktopUaIsLinuxChromeWithoutMobile() {
        val ua = UserAgents.desktop(wv)
        assertEquals("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36", ua)
        assertFalse(ua.contains("Android"))
        assertFalse(ua.contains("Mobile"))
    }

    @Test fun fallbackWhenChromeVersionUnknown() {
        assertEquals(120, UserAgents.chromeMajor(null))
        assertEquals(120, UserAgents.chromeMajor("garbage"))
        assertTrue(UserAgents.forMode(true, null).contains("Chrome/120.0.0.0"))
        assertEquals(UserAgents.mobile(wv), UserAgents.forMode(false, wv))
    }

    @Test fun rememberedSitesOverrideDefault() {
        val d = setOf("manga.example"); val m = setOf("shop.example")
        assertTrue(DesktopPolicy.resolve("www.manga.example", false, d, m))
        assertFalse(DesktopPolicy.resolve("shop.example", true, d, m))
        assertTrue(DesktopPolicy.resolve("other.example", true, d, m))
        assertFalse(DesktopPolicy.resolve("other.example", false, d, m))
        assertTrue(DesktopPolicy.resolve(null, true, d, m))
    }

    @Test fun rememberMovesHostBetweenSets() {
        val (d, m) = DesktopPolicy.remember("WWW.Site.com", true, emptySet(), setOf("site.com"))
        assertEquals(setOf("site.com"), d); assertEquals(emptySet<String>(), m)
        val (d2, m2) = DesktopPolicy.remember("site.com", false, d, m)
        assertEquals(emptySet<String>(), d2); assertEquals(setOf("site.com"), m2)
    }
}
