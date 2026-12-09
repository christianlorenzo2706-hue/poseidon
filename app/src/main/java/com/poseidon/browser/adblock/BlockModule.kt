package com.poseidon.browser.adblock

/**
 * Les sept modules de blocage indépendants. Chaque module est activable,
 * désactivable (globalement, temporairement ou par site) sans affecter les autres.
 */
enum class BlockModule(val key: String, val label: String, val description: String) {
    ADBLOCK("adblock", "AdBlock", "Bloque les requêtes vers les serveurs publicitaires connus (EasyList, Peter Lowe)."),
    ANTI_POPUP("popup", "Anti-Popup", "Bloque les nouvelles fenêtres ouvertes sans action de votre part ou vers une régie publicitaire."),
    ANTI_REDIRECT("redirect", "Anti-Redirect", "Bloque les redirections automatiques vers un autre site sans clic de votre part."),
    ANTI_TRACKER("tracker", "Anti-Tracker", "Bloque les requêtes vers les traqueurs connus (EasyPrivacy)."),
    ANTI_OVERLAY("overlay", "Anti-Overlay", "Retire les superpositions publicitaires plein écran qui masquent la page."),
    ANTI_SCRIPT("script", "Anti-Script", "Bloque les scripts publicitaires identifiés par leur adresse, même hébergés par le site."),
    ANTI_CLICKBAIT("clickbait", "Anti-Clickbait", "Neutralise les zones de clic invisibles qui déclenchent des publicités.");

    companion object {
        fun fromKey(key: String): BlockModule? = entries.firstOrNull { it.key == key }
    }
}
