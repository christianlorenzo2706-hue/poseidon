package com.poseidon.browser.hermes

import com.poseidon.browser.hermes.translation.OpenAiTranslator
import com.poseidon.browser.hermes.translation.TranslationException
import com.poseidon.browser.hermes.translation.TranslationRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HermesMiscTest {

    @Test fun placeholdersProtectAndRestore() {
        val terms = listOf(GlossaryTerm("ルフィ", "Luffy"), GlossaryTerm("麦わら", "Chapeau de paille"))
        val p = Placeholders.protect("ルフィは麦わらだ", terms)
        assertFalse(p.text.contains("ルフィ"))
        assertEquals(2, p.tokens.size)
        val translated = p.text.replace("は", " est ").replace("だ", ".")
        val r = Placeholders.restore(translated, p.tokens)
        assertTrue(r.text, r.text.contains("Luffy") && r.text.contains("Chapeau de paille"))
        assertTrue(r.lost.isEmpty())
    }

    @Test fun lostPlaceholderIsReported() {
        val p = Placeholders.protect("Hello Gojo", listOf(GlossaryTerm("Gojo", "Gojo")))
        val r = Placeholders.restore("Bonjour", p.tokens)
        assertEquals(listOf("Gojo"), r.lost)
    }

    @Test fun placeholderSurvivesCaseChange() {
        val p = Placeholders.protect("Hi Zed", listOf(GlossaryTerm("Zed", "Zède")))
        val r = Placeholders.restore("Salut " + p.tokens.keys.first().lowercase(), p.tokens)
        assertEquals("Salut Zède", r.text)
    }

    @Test fun cacheKeysDependOnContentAndOptions() {
        val h1 = HermesKeys.sha256("page-1".byteInputStream())
        val h2 = HermesKeys.sha256("page-2".byteInputStream())
        assertNotEquals(h1, h2)
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", HermesKeys.sha256("".byteInputStream()))
        val a = HermesKeys.translation(h1, "JAPANESE", "auto", "fr", "Hors ligne", "g1", false)
        assertNotEquals(a, HermesKeys.translation(h1, "JAPANESE", "auto", "en", "Hors ligne", "g1", false))
        assertNotEquals(a, HermesKeys.translation(h2, "JAPANESE", "auto", "fr", "Hors ligne", "g1", false))
        assertNotEquals(a, HermesKeys.translation(h1, "JAPANESE", "auto", "fr", "Hors ligne", "g2", false))
        assertNotEquals(a, HermesKeys.translation(h1, "JAPANESE", "auto", "fr", "Hors ligne", "g1", true))
        assertEquals(a, HermesKeys.translation(h1, "JAPANESE", "auto", "fr", "Hors ligne", "g1", false))
        assertTrue(HermesKeys.fileName("tr-a/b c").matches(Regex("[A-Za-z0-9_.-]+")))
        assertNotEquals(HermesKeys.ocr(h1, "LATIN"), HermesKeys.ocr(h1, "JAPANESE"))
    }

    @Test fun glossaryHashIsOrderIndependent() {
        val a = listOf(GlossaryTerm("a", "x"), GlossaryTerm("b", "y"))
        assertEquals(Placeholders.hashOf(a), Placeholders.hashOf(a.reversed()))
        assertNotEquals(Placeholders.hashOf(a), Placeholders.hashOf(listOf(GlossaryTerm("a", "z"), GlossaryTerm("b", "y"))))
    }

    @Test fun inpaintFillsOnlyMaskedPixels() {
        val w = 5; val h = 5
        val argb = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        argb[12] = 0xFF000000.toInt()
        val mask = BooleanArray(w * h) { it == 12 }
        val out = Inpaint.fill(argb, w, h, mask)
        assertEquals(0xFFFFFFFF.toInt(), out[12])
        assertEquals(0, out[0]) // transparent ailleurs : l'original reste visible
    }

    @Test fun openAiResponseParsing() {
        assertEquals(listOf("Salut", "Ça va ?"), OpenAiTranslator.parseArray("```json\n[\"Salut\", \"Ça va ?\"]\n```", 2))
        try { OpenAiTranslator.parseArray("[\"a\"]", 2); throw AssertionError("expected") } catch (_: TranslationException) {}
    }

    @Test fun openAiPromptCarriesGlossaryContextAndLimits() {
        val t = OpenAiTranslator("https://example.invalid/v1", "m", "k")
        val (sys, user) = t.buildPrompt(TranslationRequest("ja", "fr", listOf("こんにちは"), listOf(GlossaryTerm("ルフィ", "Luffy")),
            listOf("前のページ" to "page précédente"), listOf(20)))
        assertTrue(sys.contains("JSON array"))
        assertTrue(user.contains("ルフィ => Luffy"))
        assertTrue(user.contains("page précédente"))
        assertTrue(user.contains("max_chars"))
        assertFalse("aucune image dans la requête", user.contains("image_url"))
    }

    @Test fun queueRunsCurrentPageFirstThenPreloads() = runBlocking {
        val order = mutableListOf<Int>()
        val gate = CompletableDeferred<Unit>()
        val q = PageWorkQueue(this) { t -> if (t.index == 9) gate.await(); order += t.index }
        q.start()
        q.submit(PageWorkQueue.Task(9, "k9", 0)) // occupe le traitement
        delay(50)
        q.submit(PageWorkQueue.Task(3, "k3", 2))
        q.submit(PageWorkQueue.Task(1, "k1", 0))
        q.submit(PageWorkQueue.Task(2, "k2", 1))
        gate.complete(Unit)
        withTimeout(2000) { while (order.size < 4) delay(10) }
        assertEquals(listOf(9, 1, 2, 3), order)
        q.stop()
    }

    @Test fun fastPageChangeCancelsAbandonedPage() = runBlocking {
        val done = mutableListOf<Int>()
        val q = PageWorkQueue(this) { t -> if (t.index == 0) awaitCancellation(); delay(10); done += t.index }
        q.start()
        q.submit(PageWorkQueue.Task(0, "k0", 0))
        delay(50)
        // l'utilisateur passe rapidement aux pages 1 puis 5 : 0 et 1 sont abandonnées
        q.retain(setOf(1, 2)); q.submit(PageWorkQueue.Task(1, "k1", 0)); q.submit(PageWorkQueue.Task(2, "k2", 1))
        q.retain(setOf(5)); q.submit(PageWorkQueue.Task(5, "k5", 0))
        withTimeout(2000) { while (done.isEmpty() || q.pendingIndexes().isNotEmpty()) delay(10) }
        delay(50)
        assertEquals(listOf(5), done)
        assertTrue(q.cancelled.any { it.index == 0 })
        q.stop()
    }

    @Test fun samePageSameKeyIsNotDuplicated() = runBlocking {
        var runs = 0
        val gate = CompletableDeferred<Unit>()
        val q = PageWorkQueue(this) { runs++; gate.await() }
        q.start()
        q.submit(PageWorkQueue.Task(4, "k", 0))
        delay(50)
        q.submit(PageWorkQueue.Task(4, "k", 0))
        assertTrue(q.pendingIndexes().isEmpty())
        gate.complete(Unit)
        delay(50)
        assertEquals(1, runs)
        q.stop()
    }
}
