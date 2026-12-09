package com.poseidon.browser.ariane

import com.poseidon.browser.data.ArianeDao
import com.poseidon.browser.data.ArianeEntity
import com.poseidon.browser.tabs.BrowserTab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Système Ariane : apprend les sommaires, mémorise les retours manuels et
 * calcule pour chaque onglet la page de sommaire vers laquelle revenir.
 */
class ArianeManager(private val dao: ArianeDao, private val scope: CoroutineScope) {
    @Volatile private var saved: List<ArianeResolver.Saved> = emptyList()
    val entries = dao.all()

    fun start(onChanged: () -> Unit) {
        scope.launch {
            dao.all().collect { list ->
                saved = list.map { ArianeResolver.Saved(it.host, it.seriesSlug, it.summaryUrl, it.title, it.manual) }
                onChanged()
            }
        }
    }

    /**
     * Met à jour la mémoire de l'onglet après le chargement d'une page.
     * @param chapterLinks nombre de liens de chapitres détectés (-1 si inconnu)
     */
    fun onPage(tab: BrowserTab, url: String, title: String, chapterLinks: Int, autoDetect: Boolean) {
        if (tab.isPrivate && !autoDetect) return
        val a = ArianeDetector.analyze(url, chapterLinks.coerceAtLeast(0))
        val host = a.host ?: return
        if (autoDetect) {
            when (a.kind) {
                ArianeDetector.PageKind.SUMMARY -> {
                    val mem = ArianeResolver.TabMemory(host, a.seriesSlug, url, title.ifBlank { url })
                    tab.arianeMemory = mem
                    if (!tab.isPrivate && a.seriesSlug != null) learn(host, a.seriesSlug, url, mem.title)
                }
                ArianeDetector.PageKind.UNKNOWN -> if (chapterLinks >= 0) {
                    tab.lastNonChapter = ArianeResolver.TabMemory(host, a.seriesSlug, url, title.ifBlank { url })
                }
                ArianeDetector.PageKind.CHAPTER -> {
                    val prev = tab.lastNonChapter
                    val mem = tab.arianeMemory
                    val memMatches = mem != null && mem.host == host &&
                        (mem.slug == null || a.seriesSlug == null || ArianeDetector.sameSeries(mem.slug, a.seriesSlug))
                    // La page d'où l'on est entré dans le premier chapitre devient le sommaire de l'onglet.
                    if (!memMatches && prev != null && prev.host == host &&
                        (a.seriesSlug == null || prev.slug == null || ArianeDetector.sameSeries(prev.slug, a.seriesSlug))) {
                        tab.arianeMemory = prev
                    }
                }
            }
        }
        refresh(tab)
    }

    fun refresh(tab: BrowserTab) {
        val url = tab.url
        if (url.isBlank() || tab.showHome) {
            tab.arianeTarget = null
            return
        }
        val a = ArianeDetector.analyze(url)
        tab.arianeTarget = ArianeResolver.resolve(url, a, saved, tab.arianeMemory)
    }

    private fun learn(host: String, slug: String, url: String, title: String) = scope.launch {
        val existing = dao.find(host, slug)
        if (existing?.manual == true) return@launch
        dao.insert(ArianeEntity(id = existing?.id ?: 0, host = host, seriesSlug = slug, summaryUrl = url,
            title = title, manual = false, updatedAt = System.currentTimeMillis()))
    }

    /** « Définir cette page comme sommaire ». */
    fun setManual(tab: BrowserTab, url: String, title: String) = scope.launch {
        val a = ArianeDetector.analyze(url)
        val host = a.host ?: return@launch
        val slug = a.seriesSlug.takeIf { a.kind != ArianeDetector.PageKind.CHAPTER } ?: ""
        val existing = dao.find(host, slug)
        dao.insert(ArianeEntity(id = existing?.id ?: 0, host = host, seriesSlug = slug, summaryUrl = url,
            title = title.ifBlank { url }, manual = true, updatedAt = System.currentTimeMillis()))
        tab.arianeMemory = ArianeResolver.TabMemory(host, a.seriesSlug, url, title.ifBlank { url })
    }

    fun edit(id: Long, url: String, title: String) = scope.launch { dao.edit(id, url, title, System.currentTimeMillis()) }
    fun delete(id: Long) = scope.launch { dao.delete(id) }
    fun clearAll() = scope.launch { dao.clear() }
}
