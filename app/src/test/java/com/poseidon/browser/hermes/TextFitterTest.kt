package com.poseidon.browser.hermes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextFitterTest {
    private val mono = TextFitter.Measure { s, size -> s.length * size * 0.6f }

    @Test fun shortTextFitsLarge() {
        val area = TextFitter.Area(Box(0, 0, 400, 200), emptyList(), padding = 0.05f)
        val f = TextFitter.fit("Bonjour", area, 10f, 60f, mono)
        assertTrue(f.fits)
        assertEquals(1, f.lines.size)
        assertTrue(f.size > 50f)
    }

    @Test fun longerTextGetsSmallerAndWraps() {
        val area = TextFitter.Area(Box(0, 0, 300, 300), emptyList())
        val a = TextFitter.fit("Salut", area, 10f, 80f, mono)
        val b = TextFitter.fit("Je ne pensais vraiment pas te revoir ici après tout ce temps passé loin", area, 10f, 80f, mono)
        assertTrue(b.fits)
        assertTrue(b.size < a.size)
        assertTrue(b.lines.size > 1)
        // chaque ligne tient dans la largeur et le bloc dans la hauteur
        b.lines.forEach { assertTrue(mono.width(it.text, b.size) <= 300f) }
        assertTrue(b.lines.last().top + b.lineHeight <= 300f + 0.5f)
    }

    @Test fun tooLongForMinimumSizeDoesNotFit() {
        val area = TextFitter.Area(Box(0, 0, 60, 40), emptyList())
        val f = TextFitter.fit("Une phrase beaucoup trop longue pour une si petite bulle", area, 14f, 30f, mono)
        assertFalse(f.fits)
    }

    @Test fun linesRespectBubbleShape() {
        // bulle en losange : étroite en haut et en bas, large au milieu
        val spans = (0 until 200).map { y -> val half = 100 - kotlin.math.abs(100 - y); Span(y, 100 - half, 100 + half) }
        val area = TextFitter.Area(Box(0, 0, 200, 200), spans, padding = 0.05f)
        val f = TextFitter.fit("un deux trois quatre cinq six sept", area, 8f, 40f, mono)
        assertTrue(f.fits)
        for (l in f.lines) {
            val (left, right) = area.usable(l.top, l.top + f.lineHeight)
            assertTrue(mono.width(l.text, f.size) <= right - left + 0.01f)
        }
    }

    @Test fun capacityGrowsWithArea() {
        val small = TextFitter.capacity(TextFitter.Area(Box(0, 0, 100, 60), emptyList()), 12f)
        val big = TextFitter.capacity(TextFitter.Area(Box(0, 0, 400, 300), emptyList()), 12f)
        assertTrue(big > small)
    }
}
