package com.poseidon.browser.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterTest {
    private val easyList = """
        [Adblock Plus 2.0]
        ! commentaire
        ||doubleclick.net^
        ||adserver.example^${'$'}third-party
        ||onlyscripts.example^${'$'}script
        ||site-specific.example^${'$'}domain=foo.com
        ||popup-only.example^${'$'}popup
        @@||safe.doubleclick.net^
        ##.ad-banner
        example.com##.sponsored
        /popunder.js
        -ad-loader.js${'$'}script
        .php?zoneid=${'$'}script
        /banner-image.${'$'}image
        0.0.0.0 hosts-style.example
        plain-domain.example
    """.trimIndent()

    private val set = FilterParser.parse(easyList)

    @Test fun parsesDomainRules() {
        assertTrue("doubleclick.net" in set.hosts)
        assertTrue("adserver.example" in set.thirdPartyHosts)
        assertTrue("onlyscripts.example" in set.hosts)
        assertTrue("hosts-style.example" in set.hosts)
        assertTrue("plain-domain.example" in set.hosts)
        assertFalse("site-specific.example" in set.hosts)
        assertFalse("popup-only.example" in set.hosts)
        assertTrue("safe.doubleclick.net" in set.exceptions)
    }

    @Test fun matchesSubdomainsAndExceptions() {
        assertTrue(set.matchesHost("ad.g.doubleclick.net", true))
        assertFalse(set.matchesHost("safe.doubleclick.net", true))
        assertFalse(set.matchesHost("notdoubleclick.net", true))
        assertTrue(set.matchesHost("cdn.adserver.example", true))
        assertFalse(set.matchesHost("cdn.adserver.example", false))
    }

    @Test fun scriptPatterns() {
        assertEquals(3, set.scriptPatterns.size)
        assertNotNull(set.matchesScript("https://manga.example/js/popunder.js?v=2"))
        assertNotNull(set.matchesScript("https://x.example/static/main-ad-loader.js"))
        assertNotNull(set.matchesScript("https://x.example/serve.php?zoneid=12"))
        assertNull(set.matchesScript("https://x.example/reader.js"))
    }

    @Test fun wildcardAndAnchor() {
        val p = ScriptPattern(".com/watch.*.js?key=")
        assertTrue(p.matches("https://a.com/watch.123.js?key=9"))
        assertFalse(p.matches("https://a.com/watch.js"))
        val end = ScriptPattern(".com/b.js|")
        assertTrue(end.matches("https://x.com/b.js"))
        assertFalse(end.matches("https://x.com/b.js?x=1"))
    }

    @Test fun compactRoundTrip() {
        val text = set.toCompactText("test")
        val again = FilterParser.parse(text)
        assertEquals(set.hosts, again.hosts)
        assertEquals(set.thirdPartyHosts, again.thirdPartyHosts)
        assertEquals(set.exceptions, again.exceptions)
        assertEquals(set.scriptPatterns.map { it.raw }, again.scriptPatterns.map { it.raw })
    }

    @Test fun engineNeverBlocksFirstPartyImagesOrMainFrame() {
        val ads = FilterParser.parse("||manga-cdn.example^\n||ads.example^")
        val engine = FilterEngine(ads = ads)
        val all: (BlockModule) -> Boolean = { true }
        // page principale : jamais bloquée
        assertNull(engine.shouldBlock(FilterEngine.Request("https://ads.example/", "ads.example", true), all))
        // image du même site : jamais bloquée même si listée
        assertNull(engine.shouldBlock(FilterEngine.Request("https://img.manga-cdn.example/p/1.webp", "manga-cdn.example", false, "image/avif,image/webp"), all))
        // régie tierce : bloquée
        assertEquals(BlockModule.ADBLOCK, engine.shouldBlock(FilterEngine.Request("https://ads.example/x.js", "reader.example", false), all))
        // image d'un CDN tiers non listé : passe
        assertNull(engine.shouldBlock(FilterEngine.Request("https://cdn.other.example/page1.jpg", "reader.example", false), all))
    }

    @Test fun modulesAreIndependent() {
        val engine = FilterEngine(
            ads = FilterParser.parse("||ads.example^"),
            trackers = FilterParser.parse("||tracker.example^"),
            scripts = FilterParser.parse("s /popunder.js")
        )
        val noAds: (BlockModule) -> Boolean = { it != BlockModule.ADBLOCK }
        assertNull(engine.shouldBlock(FilterEngine.Request("https://ads.example/a.js", "site.example", false), noAds))
        assertEquals(BlockModule.ANTI_TRACKER, engine.shouldBlock(FilterEngine.Request("https://tracker.example/t.gif", "site.example", false), noAds))
        assertEquals(BlockModule.ANTI_SCRIPT, engine.shouldBlock(FilterEngine.Request("https://site.example/js/popunder.js", "site.example", false), noAds))
        val noScript: (BlockModule) -> Boolean = { it != BlockModule.ANTI_SCRIPT }
        assertNull(engine.shouldBlock(FilterEngine.Request("https://site.example/js/popunder.js", "site.example", false), noScript))
    }

    @Test fun domainUtils() {
        assertEquals("example.co.uk", DomainUtils.registrableDomain("a.b.example.co.uk"))
        assertEquals("example.com", DomainUtils.registrableDomain("img.example.com"))
        assertTrue(DomainUtils.isSameSite("cdn.example.com", "www.example.com"))
        assertFalse(DomainUtils.isSameSite("example.com", "other.com"))
        assertEquals("manga.example", DomainUtils.hostOf("https://www.manga.example/x?y=1"))
    }

    @Test fun bundledListsParse() {
        val dir = java.io.File("src/main/assets/filters")
        if (!dir.exists()) return
        val ads = FilterParser.parse(java.io.File(dir, "ads.txt").readText(), keepScripts = false)
        val trackers = FilterParser.parse(java.io.File(dir, "trackers.txt").readText(), keepScripts = false)
        val scripts = FilterParser.parse(java.io.File(dir, "scripts.txt").readText())
        assertTrue(ads.hosts.size > 10_000)
        assertTrue(trackers.hosts.size > 10_000)
        assertTrue(scripts.scriptPatterns.size > 100)
        assertTrue(ads.matchesHost("googleads.g.doubleclick.net", true))
        // Les grands CDN d'images ne doivent pas être listés.
        listOf("i.imgur.com", "cdn.jsdelivr.net", "lh3.googleusercontent.com", "uploads.mangadex.org").forEach {
            assertFalse("$it ne doit pas être bloqué", ads.matchesHost(it, true))
        }
    }
}
