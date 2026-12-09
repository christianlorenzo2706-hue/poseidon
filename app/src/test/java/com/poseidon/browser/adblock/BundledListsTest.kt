package com.poseidon.browser.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** Listes réellement embarquées : les ressources d'un lecteur de galerie ne doivent pas être bloquées. */
class BundledListsTest {
    private val dir = File("src/main/assets/filters")
    private val engine = FilterEngine(
        FilterParser.parse(File(dir, "ads.txt").readText(), keepScripts = false),
        FilterParser.parse(File(dir, "trackers.txt").readText(), keepScripts = false),
        FilterParser.parse(File(dir, "scripts.txt").readText(), keepScripts = true)
    )
    private fun block(url: String, accept: String?) = engine.shouldBlock(FilterEngine.Request(url, "hitomi.la", false, accept)) { true }

    @Test fun readerResourcesFromCdnPass() {
        for (u in listOf("reader.js", "common.js", "gg.js", "decode_webp.js", "jquery.min.js", "js.cookie.js", "bootstrap/js/bootstrap.min.js"))
            assertNull(u, block("https://ltn.gold-usergeneratedcontent.net/$u", "*/*"))
        assertNull(block("https://ltn.gold-usergeneratedcontent.net/reader.css", "text/css,*/*;q=0.1"))
        assertNull(block("https://ltn.gold-usergeneratedcontent.net/galleries/4391154.js", "*/*"))
        assertNull(block("https://a2.gold-usergeneratedcontent.net/1765281600/1234/abcdef0123456789.webp", "image/avif,image/webp,*/*"))
        assertNull(block("https://a2.gold-usergeneratedcontent.net/1765281600/1234/abcdef0123456789.avif", "image/avif,image/webp,*/*"))
    }

    @Test fun adNetworksOnTheSamePageAreBlocked() {
        assertEquals(BlockModule.ADBLOCK, block("https://js.wpadmngr.com/static/adManager.js", "*/*"))
        assertEquals(BlockModule.ADBLOCK, block("https://pagead2.googlesyndication.com/pagead/show_ads.js", "*/*"))
    }
}
