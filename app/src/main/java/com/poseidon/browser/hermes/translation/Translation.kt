package com.poseidon.browser.hermes.translation

import com.poseidon.browser.hermes.GlossaryTerm

/** Demande de traduction d'une page : uniquement du texte (jamais d'image). */
data class TranslationRequest(
    val sourceLang: String,
    val targetLang: String,
    val texts: List<String>,
    val glossary: List<GlossaryTerm>,
    /** Pages précédentes de la même série : (texte d'origine, traduction), pour la cohérence. */
    val context: List<Pair<String, String>> = emptyList(),
    /** Longueur maximale souhaitée par bulle (indication, moteurs contextuels seulement). */
    val maxChars: List<Int>? = null
)

class TranslationException(message: String, val offline: Boolean = false, val missingModel: String? = null) : Exception(message)

interface TranslationEngine {
    /** Libellé affiché dans le lecteur pour indiquer clairement le mode actif. */
    val label: String
    val online: Boolean
    suspend fun translate(req: TranslationRequest): List<String>
    fun release() {}
}

/** Langues proposées comme cible ou source (codes ML Kit / BCP-47). */
object Languages {
    val names = linkedMapOf(
        "fr" to "Français", "en" to "Anglais", "ja" to "Japonais", "ko" to "Coréen", "zh" to "Chinois",
        "es" to "Espagnol", "de" to "Allemand", "it" to "Italien", "pt" to "Portugais", "ru" to "Russe",
        "ar" to "Arabe", "nl" to "Néerlandais", "pl" to "Polonais", "tr" to "Turc", "id" to "Indonésien",
        "th" to "Thaï", "vi" to "Vietnamien", "uk" to "Ukrainien", "el" to "Grec", "ro" to "Roumain"
    )
    fun name(code: String) = names[code] ?: code
}
