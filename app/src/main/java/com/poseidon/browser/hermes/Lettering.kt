package com.poseidon.browser.hermes

/**
 * Le lettrage des bandes dessinées est souvent tout en majuscules ; certains moteurs (ML Kit hors ligne)
 * renvoient alors le texte sans le traduire. On repasse ces textes en casse de phrase avant traduction.
 */
object Lettering {
    /** Vrai si le texte latin est (presque) entièrement en majuscules. */
    fun isAllCaps(text: String): Boolean {
        val letters = text.filter { it.isLetter() && it.code < 0x250 }
        if (letters.length < 2) return false
        return letters.count { it.isUpperCase() } >= letters.length * 0.9
    }

    /** « IS ANYONE THERE? I'M HERE. » → « Is anyone there? I'm here. » (texte non majuscule : inchangé). */
    fun sentenceCase(text: String): String {
        if (!isAllCaps(text)) return text
        val sb = StringBuilder(text.length)
        var startOfSentence = true
        for (c in text.lowercase()) {
            if (c.isLetter()) {
                sb.append(if (startOfSentence) c.uppercaseChar() else c)
                startOfSentence = false
            } else {
                sb.append(c)
                if (c == '.' || c == '!' || c == '?' || c == '…') startOfSentence = true
            }
        }
        // pronom anglais « I » (et ses contractions)
        return Regex("(?<![\\p{L}'’])i(?=$|[^\\p{L}]|['’](?:m|ll|d|ve)\\b)").replace(sb, "I")
    }
}
