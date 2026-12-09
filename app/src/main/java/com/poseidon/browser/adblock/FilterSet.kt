package com.poseidon.browser.adblock

/**
 * Ensemble de règles compilé à partir d'une liste de filtrage
 * (format EasyList/Adblock Plus, fichier hosts, liste de domaines ou format compact Poséidon).
 */
class FilterSet(
    val hosts: Set<String>,
    val thirdPartyHosts: Set<String>,
    val exceptions: Set<String>,
    val scriptPatterns: List<ScriptPattern>
) {
    val size: Int get() = hosts.size + thirdPartyHosts.size + scriptPatterns.size

    /** Vrai si [host] (ou un domaine parent) est listé. [thirdParty] = la requête vient d'un autre site. */
    fun matchesHost(host: String, thirdParty: Boolean): Boolean {
        if (DomainUtils.forEachSuffix(host) { it in exceptions }) return false
        return DomainUtils.forEachSuffix(host) { it in hosts || (thirdParty && it in thirdPartyHosts) }
    }

    fun matchesScript(url: String): ScriptPattern? {
        val lower = url.lowercase()
        return scriptPatterns.firstOrNull { it.matches(lower) }
    }

    fun toCompactText(header: String): String = buildString {
        header.lines().forEach { append("# ").append(it).append('\n') }
        hosts.sorted().forEach { append("h ").append(it).append('\n') }
        thirdPartyHosts.sorted().forEach { append("t ").append(it).append('\n') }
        exceptions.sorted().forEach { append("x ").append(it).append('\n') }
        scriptPatterns.forEach { append("s ").append(it.raw).append('\n') }
    }

    companion object {
        val EMPTY = FilterSet(emptySet(), emptySet(), emptySet(), emptyList())

        fun merge(sets: List<FilterSet>): FilterSet = FilterSet(
            sets.flatMapTo(HashSet()) { it.hosts },
            sets.flatMapTo(HashSet()) { it.thirdPartyHosts },
            sets.flatMapTo(HashSet()) { it.exceptions },
            sets.flatMap { it.scriptPatterns }.distinctBy { it.raw }
        )
    }
}

/** Motif d'URL simple : '*' = n'importe quelle suite de caractères, '|' final = fin de l'URL. */
class ScriptPattern(val raw: String) {
    private val endAnchored = raw.endsWith("|")
    private val parts: List<String> = raw.removeSuffix("|").split('*').filter { it.isNotEmpty() }

    fun matches(lowerUrl: String): Boolean {
        if (parts.isEmpty()) return false
        val target = if (endAnchored) lowerUrl.substringBefore('#') else lowerUrl
        var from = 0
        var lastEnd = 0
        for ((i, p) in parts.withIndex()) {
            val idx = if (endAnchored && i == parts.lastIndex) {
                val cand = target.length - p.length
                if (cand >= from && target.startsWith(p, cand)) cand else -1
            } else target.indexOf(p, from)
            if (idx < 0) return false
            from = idx + p.length
            lastEnd = from
        }
        return !endAnchored || lastEnd == target.length
    }
}
