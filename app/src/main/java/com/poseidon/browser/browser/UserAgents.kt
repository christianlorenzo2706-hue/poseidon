package com.poseidon.browser.browser

/**
 * Agents utilisateurs « comme Chrome » (Kotlin pur, testé).
 * L'agent par défaut d'une WebView contient « ; wv » et « Version/4.0 » : certains sites
 * y reconnaissent une WebView et servent une autre mise en page que dans Chrome.
 */
object UserAgents {
    private const val FALLBACK_MAJOR = 120
    private val chrome = Regex("Chrome/(\\d+)")

    fun chromeMajor(webViewDefault: String?): Int =
        webViewDefault?.let { chrome.find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: FALLBACK_MAJOR

    /** Chrome Android (agent « réduit » : Android 10, appareil K). */
    fun mobile(webViewDefault: String?): String =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/${chromeMajor(webViewDefault)}.0.0.0 Mobile Safari/537.36"

    /** « Version pour ordinateur » de Chrome Android (Linux x86_64, sans « Mobile »). */
    fun desktop(webViewDefault: String?): String =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/${chromeMajor(webViewDefault)}.0.0.0 Safari/537.36"

    fun forMode(desktop: Boolean, webViewDefault: String?) = if (desktop) desktop(webViewDefault) else mobile(webViewDefault)
}

/** Choix mobile / ordinateur pour un site (Kotlin pur, testé). */
object DesktopPolicy {
    /** Les sites mémorisés l'emportent sur la valeur par défaut. */
    fun resolve(host: String?, default: Boolean, desktopHosts: Set<String>, mobileHosts: Set<String>): Boolean {
        val h = host?.lowercase()?.removePrefix("www.") ?: return default
        return when {
            h in desktopHosts -> true
            h in mobileHosts -> false
            else -> default
        }
    }

    /** Nouveaux ensembles après un choix explicite de l'utilisateur pour [host]. */
    fun remember(host: String, desktop: Boolean, desktopHosts: Set<String>, mobileHosts: Set<String>): Pair<Set<String>, Set<String>> {
        val h = host.lowercase().removePrefix("www.")
        return if (desktop) (desktopHosts + h) to (mobileHosts - h) else (desktopHosts - h) to (mobileHosts + h)
    }
}
