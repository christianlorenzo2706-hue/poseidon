package com.poseidon.browser.hermes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LetteringTest {
    @Test fun allCapsBecomesSentenceCase() {
        assertEquals("Is anyone there?", Lettering.sentenceCase("IS ANYONE THERE?"))
        assertEquals("I told you. I'm here, and I-", Lettering.sentenceCase("I TOLD YOU. I'M HERE, AND I-"))
    }
    @Test fun pronounIRestored() {
        assertEquals("Where am I? I'll go.", Lettering.sentenceCase("WHERE AM I? I'LL GO."))
    }
    @Test fun mixedCaseUntouched() {
        assertEquals("Meanwhile, at the HARBOR", Lettering.sentenceCase("Meanwhile, at the HARBOR"))
        assertEquals("ドン", Lettering.sentenceCase("ドン"))
        assertFalse(Lettering.isAllCaps("OK"[0].toString()))
    }
}
