package com.poseidon.browser.browser

import com.poseidon.browser.adblock.BlockModule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IsolationTest {
    @Test fun normalByDefault() {
        assertTrue(Isolation().isNormal)
        assertTrue(BlockModule.entries.all { Isolation.NORMAL.moduleOn(it) })
        assertEquals("aucune (fonctionnement normal)", Isolation.NORMAL.describe())
    }

    @Test fun minimalTurnsEverythingOff() {
        val m = Isolation.MINIMAL
        assertTrue(m.nativeUa); assertFalse(m.pageScript); assertFalse(m.desktopScript)
        assertTrue(BlockModule.entries.none { m.moduleOn(it) })
        // Le viewport reste celui de Chrome Android (seule la combinaison testée change).
        assertTrue(m.wideViewPort && m.overviewMode)
    }

    @Test fun progressiveStepsGoFromMinimalToNormalOneBrickAtATime() {
        val steps = Isolation.progressiveSteps()
        assertEquals(Isolation.MINIMAL, steps.first().second)
        assertEquals(Isolation.NORMAL, steps.last().second)
        for (i in 1 until steps.size) {
            val a = steps[i - 1].second; val b = steps[i].second
            var diff = 0
            if (a.nativeUa != b.nativeUa) diff++
            if (a.pageScript != b.pageScript) diff++
            if (a.desktopScript != b.desktopScript) diff++
            diff += (a.disabledModules - b.disabledModules).size
            assertEquals("étape ${steps[i].first}", 1, diff)
            assertTrue((b.disabledModules - a.disabledModules).isEmpty())
        }
    }

    @Test fun describesActiveToggles() {
        val d = Isolation(nativeUa = true, overviewMode = false, disabledModules = setOf(BlockModule.ADBLOCK)).describe()
        assertTrue(d.contains("UA natif")); assertTrue(d.contains("loadWithOverviewMode=false")); assertTrue(d.contains("AdBlock"))
    }

    @Test fun unquotesEvaluateJavascriptResults() {
        assertEquals("", Isolation.unquoteJs(null))
        assertEquals("", Isolation.unquoteJs("null"))
        assertEquals("a\nb \"c\" é\\", Isolation.unquoteJs("\"a\\nb \\\"c\\\" \\u00e9\\\\\""))
        assertEquals("{}", Isolation.unquoteJs("{}"))
    }
}
