package com.poseidon.browser.adblock

/**
 * Décision de blocage réseau pure (sans Android) : utilisée par le WebViewClient
 * et par les tests unitaires.
 */
class FilterEngine(
    @Volatile var ads: FilterSet = FilterSet.EMPTY,
    @Volatile var trackers: FilterSet = FilterSet.EMPTY,
    @Volatile var scripts: FilterSet = FilterSet.EMPTY
) {
    data class Request(
        val url: String,
        val pageHost: String?,
        val isMainFrame: Boolean,
        val acceptHeader: String? = null
    )

    /** Renvoie le module responsable du blocage, ou null si la requête doit passer. */
    fun shouldBlock(req: Request, enabled: (BlockModule) -> Boolean): BlockModule? {
        if (req.isMainFrame) return null // jamais la page demandée elle-même
        val url = req.url
        if (!url.startsWith("http://") && !url.startsWith("https://") && !url.startsWith("ws")) return null
        val host = DomainUtils.hostOf(url) ?: return null
        val thirdParty = req.pageHost == null || !DomainUtils.isSameSite(host, req.pageHost)
        val looksLikeImage = isImageRequest(url, req.acceptHeader)

        // Les images du site lui-même (pages de manga, couvertures…) ne sont jamais bloquées.
        if (!thirdParty && looksLikeImage) return null

        if (enabled(BlockModule.ADBLOCK) && ads.matchesHost(host, thirdParty)) return BlockModule.ADBLOCK
        if (enabled(BlockModule.ANTI_TRACKER) && trackers.matchesHost(host, thirdParty)) return BlockModule.ANTI_TRACKER
        if (enabled(BlockModule.ANTI_SCRIPT) && !looksLikeImage && isScriptUrl(url, req.acceptHeader) && scripts.matchesScript(url) != null) {
            return BlockModule.ANTI_SCRIPT
        }
        return null
    }

    /** L'hôte appartient-il à une régie publicitaire / un traqueur connu ? (popups, redirections) */
    fun isKnownAdHost(host: String?): Boolean {
        if (host == null) return false
        return ads.matchesHost(host, true) || trackers.matchesHost(host, true)
    }

    companion object {
        private val imageExt = Regex("\\.(jpe?g|png|gif|webp|avif|bmp|svg|ico|heic)$", RegexOption.IGNORE_CASE)
        private val scriptExt = Regex("\\.m?js$", RegexOption.IGNORE_CASE)

        private fun path(url: String) = url.substringBefore('#').substringBefore('?')

        fun isImageRequest(url: String, accept: String?): Boolean {
            if (accept != null && accept.startsWith("image/")) return true
            return imageExt.containsMatchIn(path(url))
        }

        /** Requête susceptible d'être un script (extension .js ou en-tête Accept générique). */
        fun isScriptUrl(url: String, accept: String? = null): Boolean {
            if (scriptExt.containsMatchIn(path(url))) return true
            if (accept == null) return false
            return accept == "*/*"
        }
    }
}
