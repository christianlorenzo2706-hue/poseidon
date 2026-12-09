package com.poseidon.browser.ariane

/**
 * Choix du point de retour (pur, testable) à partir :
 *  - des sommaires mémorisés (manuels en priorité, puis appris automatiquement),
 *  - de la mémoire de l'onglet (dernier sommaire visité dans cet onglet),
 *  - du chemin parent déduit de l'adresse.
 */
object ArianeResolver {
    data class Saved(val host: String, val slug: String, val url: String, val title: String, val manual: Boolean)
    data class TabMemory(val host: String, val slug: String?, val url: String, val title: String)
    data class Target(val url: String, val title: String, val source: Source)
    enum class Source(val label: String) { MANUAL("défini manuellement"), LEARNED("détecté automatiquement"), TAB("mémorisé dans l'onglet"), DERIVED("déduit de l'adresse") }

    fun resolve(currentUrl: String, analysis: ArianeDetector.Analysis, saved: List<Saved>, tab: TabMemory?): Target? {
        val host = analysis.host ?: return null
        val onHost = saved.filter { it.host == host }
        val slug = analysis.seriesSlug
        val bySeries = onHost.filter { it.slug.isNotEmpty() && ArianeDetector.sameSeries(it.slug, slug) }
            .sortedByDescending { it.manual }
        val hostWide = onHost.firstOrNull { it.slug.isEmpty() && it.manual }

        val target: Target? = when (analysis.kind) {
            ArianeDetector.PageKind.CHAPTER -> {
                bySeries.firstOrNull()?.toTarget()
                    ?: tab?.takeIf { it.host == host && (it.slug == null || slug == null || ArianeDetector.sameSeries(it.slug, slug)) }
                        ?.let { Target(it.url, it.title, Source.TAB) }
                    ?: hostWide?.toTarget()
                    ?: analysis.derivedSummaryUrl?.let { Target(it, "Sommaire", Source.DERIVED) }
            }
            // Page non reconnue mais rattachée manuellement à une série
            else -> bySeries.firstOrNull { it.manual }?.toTarget()
        }
        return target?.takeIf { !sameUrl(it.url, currentUrl) }
    }

    private fun Saved.toTarget() = Target(url, title, if (manual) Source.MANUAL else Source.LEARNED)

    fun sameUrl(a: String, b: String): Boolean = norm(a) == norm(b)
    private fun norm(u: String) = u.substringBefore('#').trimEnd('/').removePrefix("https://").removePrefix("http://").removePrefix("www.")
}
