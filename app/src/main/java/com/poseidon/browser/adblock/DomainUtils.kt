package com.poseidon.browser.adblock

import java.net.URI

/** Fonctions utilitaires sur les noms d'hôte (sans dépendance Android, testables). */
object DomainUtils {
    // Suffixes publics à deux niveaux les plus courants (approximation légère de la Public Suffix List).
    private val twoLevelSuffixes = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk", "co.jp", "ne.jp", "or.jp", "com.br", "com.au", "net.au",
        "org.au", "co.nz", "co.in", "co.kr", "or.kr", "com.cn", "net.cn", "org.cn", "com.tw", "com.hk",
        "com.mx", "com.ar", "com.tr", "com.sg", "com.my", "com.ph", "com.vn", "co.id", "web.id", "co.za",
        "com.ua", "com.pl", "com.ru", "com.eg", "com.sa", "com.pk", "com.ng", "co.th", "in.th", "com.co",
        "github.io", "blogspot.com", "appspot.com", "herokuapp.com", "netlify.app", "vercel.app", "pages.dev"
    )

    fun hostOf(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return try {
            URI(url.trim().replace(" ", "%20")).host?.lowercase()?.removePrefix("www.")
        } catch (e: Exception) {
            val m = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://([^/:?#]+)").find(url.trim())
            m?.groupValues?.get(1)?.lowercase()?.removePrefix("www.")
        }
    }

    /** Domaine « enregistrable » approximatif : exemple.com pour a.b.exemple.com. */
    fun registrableDomain(host: String?): String? {
        if (host.isNullOrBlank()) return null
        val h = host.lowercase().trimEnd('.')
        if (h.all { it.isDigit() || it == '.' } || h.contains(':')) return h // IP
        val parts = h.split('.')
        if (parts.size <= 2) return h
        val lastTwo = parts.takeLast(2).joinToString(".")
        return if (lastTwo in twoLevelSuffixes) parts.takeLast(3).joinToString(".") else lastTwo
    }

    fun isSameSite(hostA: String?, hostB: String?): Boolean {
        val a = registrableDomain(hostA) ?: return false
        val b = registrableDomain(hostB) ?: return false
        return a == b
    }

    /** Itère sur l'hôte et ses domaines parents : a.b.c.com, b.c.com, c.com. */
    inline fun forEachSuffix(host: String, action: (String) -> Boolean): Boolean {
        var h = host
        while (true) {
            if (action(h)) return true
            val dot = h.indexOf('.')
            if (dot < 0 || dot == h.length - 1) return false
            h = h.substring(dot + 1)
            if (!h.contains('.')) return action(h)
        }
    }
}
