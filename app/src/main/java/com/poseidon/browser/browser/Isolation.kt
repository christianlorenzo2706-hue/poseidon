package com.poseidon.browser.browser

import com.poseidon.browser.adblock.BlockModule

/**
 * Bascules d'isolation du mode développeur, propres à un onglet et temporaires (jamais enregistrées) :
 * elles permettent de désactiver une à une les briques de Poséidon pour trouver celle qui
 * modifie l'affichage d'une page. [NORMAL] = fonctionnement habituel.
 */
data class Isolation(
    /** Agent utilisateur d'origine de la WebView du téléphone au lieu de celui de Poséidon. */
    val nativeUa: Boolean = false,
    /** Script de page (Anti-Overlay, Anti-Clickbait, Anti-Popup) et pont JavaScript. */
    val pageScript: Boolean = true,
    /** desktop.js (viewport 1280 px), seulement en version pour ordinateur. */
    val desktopScript: Boolean = true,
    val wideViewPort: Boolean = true,
    val overviewMode: Boolean = true,
    /** Modules de blocage coupés pour cet onglet. */
    val disabledModules: Set<BlockModule> = emptySet()
) {
    val isNormal: Boolean get() = this == NORMAL

    fun moduleOn(m: BlockModule): Boolean = m !in disabledModules

    fun describe(): String = buildString {
        if (isNormal) { append("aucune (fonctionnement normal)"); return@buildString }
        val parts = mutableListOf<String>()
        if (nativeUa) parts += "UA natif de la WebView"
        if (!pageScript) parts += "script de page et pont coupés"
        if (!desktopScript) parts += "desktop.js coupé"
        if (!wideViewPort) parts += "useWideViewPort=false"
        if (!overviewMode) parts += "loadWithOverviewMode=false"
        if (disabledModules.isNotEmpty()) parts += "modules coupés : " + disabledModules.joinToString { it.label }
        append(parts.joinToString(" ; "))
    }

    companion object {
        val NORMAL = Isolation()
        /** Configuration minimale : WebView brute, sans aucune injection ni blocage. */
        val MINIMAL = Isolation(nativeUa = true, pageScript = false, desktopScript = false, disabledModules = BlockModule.entries.toSet())

        /** Réactivation progressive : de la configuration minimale au fonctionnement normal, une brique à la fois. */
        fun progressiveSteps(): List<Pair<String, Isolation>> {
            val steps = mutableListOf("Configuration minimale" to MINIMAL)
            var cur = MINIMAL.copy(nativeUa = false)
            steps += "+ agent utilisateur Poséidon" to cur
            for (m in BlockModule.entries.filter { it != BlockModule.ANTI_OVERLAY && it != BlockModule.ANTI_CLICKBAIT && it != BlockModule.ANTI_POPUP }) {
                cur = cur.copy(disabledModules = cur.disabledModules - m)
                steps += "+ ${m.label}" to cur
            }
            cur = cur.copy(pageScript = true)
            steps += "+ script de page (sans ses modules)" to cur
            for (m in listOf(BlockModule.ANTI_POPUP, BlockModule.ANTI_CLICKBAIT, BlockModule.ANTI_OVERLAY)) {
                cur = cur.copy(disabledModules = cur.disabledModules - m)
                steps += "+ ${m.label}" to cur
            }
            cur = cur.copy(desktopScript = true)
            steps += "+ desktop.js (version ordinateur seulement)" to cur
            return steps
        }

        /** Décodage d'un résultat de evaluateJavascript (chaîne JSON) en texte brut. */
        fun unquoteJs(raw: String?): String {
            if (raw == null || raw == "null" || raw == "undefined") return ""
            if (raw.length < 2 || raw[0] != '"') return raw
            val sb = StringBuilder(raw.length)
            var i = 1
            while (i < raw.length - 1) {
                val c = raw[i]
                if (c == '\\' && i + 1 < raw.length - 1) {
                    when (val n = raw[i + 1]) {
                        'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                        'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                        'u' -> if (i + 5 < raw.length) { sb.append(raw.substring(i + 2, i + 6).toInt(16).toChar()); i += 4 }
                        else -> sb.append(n)
                    }
                    i += 2
                } else { sb.append(c); i++ }
            }
            return sb.toString()
        }
    }
}
