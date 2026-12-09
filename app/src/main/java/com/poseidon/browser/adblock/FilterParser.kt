package com.poseidon.browser.adblock

/**
 * Analyseur de listes de filtrage. Ne retient que les règles « réseau » sûres :
 *  - `||domaine^` (avec options neutres ou third-party) -> blocage de domaine
 *  - `@@||domaine^` -> exception
 *  - règles génériques de chemins de scripts (`/popunder.js`, `$script`) si [keepScripts]
 *  - fichiers hosts (`0.0.0.0 domaine`) et listes brutes de domaines
 * Les règles restreintes à certains sites (`$domain=`), cosmétiques (`##`) ou
 * négatives (`$~image`) sont ignorées pour ne jamais bloquer d'images de lecture par erreur.
 */
object FilterParser {
    private val allowedOptions = setOf(
        "third-party", "3p", "script", "image", "stylesheet", "subdocument", "xmlhttprequest",
        "media", "object", "ping", "other", "websocket", "font", "important", "all"
    )
    private val cosmeticOnly = setOf("generichide", "elemhide", "ghide", "ehide", "specifichide", "shide")
    private val hostRegex = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")
    private val hostsFileRegex = Regex("^(0\\.0\\.0\\.0|127\\.0\\.0\\.1|::1?)\\s+(\\S+)")

    fun isValidHost(h: String) = hostRegex.matches(h)

    fun parse(text: String, keepScripts: Boolean = true): FilterSet {
        val hosts = HashSet<String>()
        val third = HashSet<String>()
        val exc = HashSet<String>()
        val scripts = LinkedHashMap<String, ScriptPattern>()
        text.lineSequence().forEach { raw -> parseLine(raw.trim(), keepScripts, hosts, third, exc, scripts) }
        return FilterSet(hosts, third, exc, scripts.values.toList())
    }

    private fun parseLine(
        input: String, keepScripts: Boolean,
        hosts: MutableSet<String>, third: MutableSet<String>, exc: MutableSet<String>,
        scripts: MutableMap<String, ScriptPattern>
    ) {
        if (input.isEmpty() || input.startsWith("!") || input.startsWith("[")) return
        // Format compact Poséidon
        if (input.length > 2 && input[1] == ' ' && input[0] in "htxs") {
            val v = input.substring(2).trim()
            when (input[0]) {
                'h' -> if (isValidHost(v)) hosts += v
                't' -> if (isValidHost(v)) third += v
                'x' -> if (isValidHost(v)) exc += v
                's' -> if (keepScripts && v.length >= 4) scripts[v] = ScriptPattern(v)
            }
            return
        }
        if (input.startsWith("#")) return
        if (input.contains("##") || input.contains("#@#") || input.contains("#?#") || input.contains("#$#")) return

        hostsFileRegex.find(input)?.let { m ->
            val h = m.groupValues[2].lowercase()
            if (isValidHost(h) && h != "localhost") hosts += h
            return
        }

        var line = input
        val isException = line.startsWith("@@")
        if (isException) line = line.substring(2)
        var opts = emptyList<String>()
        val dollar = line.lastIndexOf('$')
        if (dollar >= 0) {
            opts = line.substring(dollar + 1).split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            line = line.substring(0, dollar)
        }

        if (line.startsWith("||")) {
            var body = line.substring(2)
            if (body.endsWith("^|")) body = body.dropLast(1)
            if (!body.endsWith("^")) return
            val host = body.dropLast(1).lowercase()
            if (!isValidHost(host)) return
            if (isException) {
                if (opts.any { it.startsWith("domain=") }) return
                if (opts.isNotEmpty() && opts.all { it in cosmeticOnly }) return
                exc += host
                return
            }
            if (opts.any { it !in allowedOptions }) return
            if ("third-party" in opts || "3p" in opts) third += host else hosts += host
            return
        }

        if (keepScripts && !isException && line.isNotEmpty() && line[0] in "-/._&?=") {
            if (line.contains('^') || line.dropLast(1).contains('|') || line.contains('\\') || line.length < 6) return
            if (opts.isNotEmpty()) {
                if ("script" !in opts || opts.any { it.startsWith("domain=") || it.startsWith("~") }) return
            } else if (!line.contains(".js")) return
            val p = line.lowercase()
            scripts[p] = ScriptPattern(p)
            return
        }

        if (!isException && opts.isEmpty()) {
            val h = line.lowercase()
            if (isValidHost(h)) hosts += h
        }
    }
}
