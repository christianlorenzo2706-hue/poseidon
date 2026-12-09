package com.poseidon.browser.browser

/**
 * Barre d'adresse intelligente : distingue une adresse d'une recherche.
 */
object UrlInput {
    private val schemeRegex = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
    private val hostLike = Regex("^(localhost|(\\d{1,3}\\.){3}\\d{1,3}|([a-zA-Z0-9\\u00a1-\\uffff-]+\\.)+[a-zA-Z\\u00a1-\\uffff]{2,63})(:\\d{1,5})?([/?#].*)?$")
    private val allowedSchemes = setOf("http", "https", "file", "about", "data", "javascript", "view-source")

    fun toUrl(input: String, engine: SearchEngine): String {
        val text = input.trim()
        if (text.isEmpty()) return ""
        val scheme = schemeRegex.find(text)?.value?.dropLast(1)?.lowercase()
        if (scheme != null && scheme in allowedSchemes && !text.contains(' ')) {
            if (scheme == "http" || scheme == "https") return text
            if (scheme == "about" || scheme == "file" || scheme == "view-source") return text
        }
        if (!text.contains(' ') && hostLike.matches(text)) {
            return if (text.startsWith("localhost") || text.matches(Regex("^(\\d{1,3}\\.){3}\\d{1,3}.*"))) "http://$text" else "https://$text"
        }
        return engine.searchUrl(text)
    }

    /** Texte affiché dans la barre lorsqu'elle n'a pas le focus. */
    fun display(url: String): String =
        url.removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')
}
