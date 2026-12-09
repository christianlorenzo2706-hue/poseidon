package com.poseidon.browser.browser

import java.net.URLEncoder

enum class SearchEngine(val label: String, private val template: String, val suggestHost: String) {
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s", "duckduckgo.com"),
    GOOGLE("Google", "https://www.google.com/search?q=%s", "google.com"),
    BING("Bing", "https://www.bing.com/search?q=%s", "bing.com"),
    QWANT("Qwant", "https://www.qwant.com/?q=%s", "qwant.com"),
    ECOSIA("Ecosia", "https://www.ecosia.org/search?q=%s", "ecosia.org"),
    STARTPAGE("Startpage", "https://www.startpage.com/do/search?q=%s", "startpage.com"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=%s", "search.brave.com");

    fun searchUrl(query: String): String = template.replace("%s", URLEncoder.encode(query, "UTF-8"))
}
