package com.poseidon.browser.hermes

/** Terme de glossaire : [source] tel qu'il apparaît dans le texte d'origine, [target] imposé dans la traduction. */
data class GlossaryTerm(val source: String, val target: String)

/**
 * Protection des noms propres / termes du glossaire pour la traduction hors ligne : chaque terme est
 * remplacé par un jeton neutre avant traduction, puis le jeton est remplacé par le terme cible.
 * Si le moteur a altéré un jeton, [restore] le signale (lost) et l'appelant peut ajouter le terme.
 */
object Placeholders {

    data class Protected(val text: String, val tokens: Map<String, String>)
    data class Restored(val text: String, val lost: List<String>)

    private const val PREFIX = "ZQX"

    fun token(i: Int) = "$PREFIX${i + 1}"

    fun protect(text: String, terms: List<GlossaryTerm>): Protected {
        var out = text
        val map = LinkedHashMap<String, String>()
        // les termes les plus longs d'abord (« Monkey D. Luffy » avant « Luffy »)
        terms.filter { it.source.isNotBlank() }.sortedByDescending { it.source.length }.forEach { term ->
            if (out.contains(term.source, ignoreCase = true)) {
                val tok = token(map.size)
                // espace autour du jeton seulement si le texte est séparé par des espaces (latin)
                out = out.replace(term.source, tok, ignoreCase = true)
                map[tok] = term.target.ifBlank { term.source }
            }
        }
        return Protected(out, map)
    }

    fun restore(translated: String, tokens: Map<String, String>): Restored {
        var out = translated
        val lost = ArrayList<String>()
        for ((tok, target) in tokens) {
            // jeton alphanumérique : tolère la casse et les variantes pleine chasse produites par certains moteurs
            val re = Regex(tok.map { if (it == 'X') "[XxＸｘ]" else it.toString() }.joinToString("") + "(?![0-9])", RegexOption.IGNORE_CASE)
            if (re.containsMatchIn(out)) out = re.replace(out, Regex.escapeReplacement(target)) else lost += target
        }
        return Restored(out, lost)
    }

    /** Remplace directement les termes (pour les moteurs en ligne, qui reçoivent aussi le glossaire en consigne). */
    fun hashOf(terms: List<GlossaryTerm>): String =
        terms.sortedBy { it.source }.joinToString("\u0001") { it.source + "\u0002" + it.target }.hashCode().toUInt().toString(16)
}
