package com.poseidon.browser.hermes

/** Modes de fonctionnement (spécification §8, §9). */
enum class HermesMode(val label: String, val help: String) {
    ORIGINAL("Original", "Aucune analyse : l'image d'origine est affichée."),
    AUTO("Automatique", "Chaque page affichée est traduite dès qu'elle est chargée, les suivantes sont préparées."),
    MANUAL("Manuel", "Rien n'est analysé tant que vous n'appuyez pas sur « Traduire la page »."),
    SELECTIVE("Sélectif", "Touchez une bulle (ou tracez une zone) pour ne traduire que celle-ci.")
}

/** Moteurs de traduction. Seul OFFLINE fonctionne sans réseau ; les moteurs en ligne utilisent votre propre clé. */
enum class HermesEngine(val label: String, val online: Boolean) {
    OFFLINE("Hors ligne (ML Kit, sur l'appareil)", false),
    DEEPL("En ligne : DeepL (votre clé API)", true),
    OPENAI("En ligne : service compatible OpenAI (votre clé API)", true)
}

/** Écriture reconnue par l'OCR ; chaque modèle est embarqué dans l'application. */
enum class OcrScript(val label: String, val defaultLang: String) {
    LATIN("Latin", "en"), JAPANESE("Japonais", "ja"), KOREAN("Coréen", "ko"), CHINESE("Chinois", "zh");

    companion object {
        fun forLanguage(lang: String): OcrScript? = when (lang.substringBefore('-').lowercase()) {
            "ja" -> JAPANESE
            "ko" -> KOREAN
            "zh" -> CHINESE
            "auto", "" -> null
            else -> LATIN
        }
    }
}

/** Résultat de l'analyse d'une page (OCR + regroupement + bulles), indépendant de la langue cible. */
data class PageAnalysis(
    val width: Int,
    val height: Int,
    val script: OcrScript,
    val language: String,
    val groups: List<TextGroup>
)

/** Une bulle prête à afficher : texte traduit, mise en page, nettoyage des pixels d'encre. */
data class RenderedBubble(
    val groupId: Int,
    val original: String,
    val translated: String,
    /** Zone repeinte (coordonnées d'origine) et image du nettoyage, transparente hors des pixels d'encre. */
    val patchBox: Box?,
    val patchFile: String?,
    val textBox: Box,
    val bubble: Box?,
    val fit: TextFitter.Fit,
    val textColor: Int,
    val haloColor: Int
)

/** État d'une page dans Hermès (affiché dans le lecteur, jamais inventé). */
sealed class HermesPageState {
    data object Idle : HermesPageState()
    data class Working(val step: String) : HermesPageState()
    data class Done(
        val key: String,
        val bubbles: List<RenderedBubble>,
        val engineLabel: String,
        val sourceLang: String,
        val skipped: Int,
        val note: String? = null
    ) : HermesPageState()
    data class Failed(val message: String, val recoverable: Boolean = true) : HermesPageState()
}
