package com.poseidon.browser.ariane

import com.poseidon.browser.adblock.DomainUtils
import java.net.URI

/**
 * Heuristiques d'Ariane (pures, testables) : reconnaître une page de chapitre,
 * en déduire l'identifiant de série et l'adresse probable du sommaire.
 */
object ArianeDetector {
    enum class PageKind { CHAPTER, SUMMARY, UNKNOWN }

    data class Analysis(
        val kind: PageKind,
        val host: String?,
        /** Identifiant normalisé de la série (ex. « onepiece »), null si inconnu. */
        val seriesSlug: String?,
        /** Sommaire déduit de l'adresse (chemin tronqué avant le segment de chapitre). */
        val derivedSummaryUrl: String?
    )

    private const val CH_WORDS = "chapter|chapitre|chapters|chap|ch|capitulo|capitolo|cap|kapitel|episode|episodio|ep|issue|chuong|bolum"

    // Segment entier de chapitre : chapter-12, chapitre_3, ch.10, c12, episode-5, 12.5
    private val chapterSegment = Regex("^(?:$CH_WORDS)[-_.\\s]?\\d+(?:[-_.]\\d+)?(?:[-_.][a-z0-9-]*)?$", RegexOption.IGNORE_CASE)
    private val chapterSegmentC = Regex("^c\\d+(?:[-_.]\\d+)?$", RegexOption.IGNORE_CASE)
    // Mot seul suivi d'un segment numérique : /chapter/12
    private val chapterWordOnly = Regex("^(?:$CH_WORDS)$", RegexOption.IGNORE_CASE)
    // Slug contenant le chapitre : one-piece-chapter-1050
    private val inlineChapter = Regex("^(.+?)[-_](?:$CH_WORDS)[-_.]?\\d+(?:[-_.]\\d+)?(?:[-_.].*)?$", RegexOption.IGNORE_CASE)
    private val uuidLike = Regex("^[0-9a-f]{8}-[0-9a-f-]{8,}$", RegexOption.IGNORE_CASE)
    private val numeric = Regex("^\\d+(?:[.-]\\d+)?$")
    private val chapterQuery = Regex("(?:^|&)(?:chapter|chapitre|ch|chap|episode|ep)=\\d+", RegexOption.IGNORE_CASE)
    private val seriesContainers = setOf("manga", "mangas", "manhwa", "manhua", "comic", "comics", "series", "serie",
        "title", "titles", "webtoon", "webtoons", "read", "lecture", "book", "books", "novel", "oeuvre", "work", "works")
    private val idSuffix = Regex("[-_.](?:[0-9a-f]{6,}|\\d+)$", RegexOption.IGNORE_CASE)

    /** Expression régulière (côté JavaScript) pour compter les liens de chapitres d'une page. */
    const val JS_CHAPTER_LINK_REGEX = "(?:^|[/_.-])(?:chapter|chapitre|chap|ch|capitulo|cap|episode|ep)[-_./]?\\\\d+|[?&](?:chapter|ch|ep)=\\\\d+"

    /** Script renvoyant le nombre de liens distincts vers des chapitres du même site. */
    val COUNT_CHAPTER_LINKS_JS = "(function(){try{var re=new RegExp('" + JS_CHAPTER_LINK_REGEX + "','i');" +
        "var h=location.hostname,seen={},n=0,as=document.querySelectorAll('a[href]');" +
        "for(var i=0;i<as.length&&i<5000;i++){var a=as[i];if(a.hostname!==h)continue;var k=a.pathname+a.search;" +
        "if(!seen[k]&&re.test(k)){seen[k]=1;n++;}}return n;}catch(e){return 0;}})()"

    fun analyze(url: String, chapterLinkCount: Int = 0): Analysis {
        val host = DomainUtils.hostOf(url)
        val uri = runCatching { URI(url) }.getOrNull()
        val path = uri?.rawPath.orEmpty()
        val query = uri?.rawQuery.orEmpty()
        val segments = path.split('/').filter { it.isNotEmpty() }.map { decode(it) }

        // 1. Chapitre identifié par un segment dédié
        for ((i, seg) in segments.withIndex()) {
            val next = segments.getOrNull(i + 1)
            val isChapterSeg = chapterSegment.matches(seg) || chapterSegmentC.matches(seg) ||
                (chapterWordOnly.matches(seg) && next != null && (numeric.matches(next) || uuidLike.matches(next)))
            val isNumericAfterSeries = numeric.matches(seg) && i >= 1 && i == segments.lastIndex &&
                !numeric.matches(segments[i - 1]) && looksLikeSeries(segments.subList(0, i))
            if (isChapterSeg || isNumericAfterSeries) {
                val base = segments.subList(0, i)
                if (base.isEmpty()) return Analysis(PageKind.CHAPTER, host, null, null)
                val slug = slugFrom(base)
                return Analysis(PageKind.CHAPTER, host, slug, buildUrl(uri, base))
            }
        }
        // 2. Chapitre intégré dans le slug : /read/one-piece-chapter-1050
        segments.lastOrNull()?.let { last ->
            inlineChapter.matchEntire(last)?.let { m ->
                val seriesPart = m.groupValues[1]
                val base = segments.dropLast(1)
                // On ne devine jamais une adresse : seul un chemin parent réel est proposé.
                val derived = if (base.isNotEmpty() && base.last().lowercase() !in seriesContainers) buildUrl(uri, base) else null
                return Analysis(PageKind.CHAPTER, host, normalize(seriesPart), derived)
            }
        }
        // 3. Chapitre en paramètre : ?chapter=12
        if (chapterQuery.containsMatchIn(query)) {
            return Analysis(PageKind.CHAPTER, host, slugFrom(segments), buildUrl(uri, segments))
        }
        // 4. Page qui liste beaucoup de chapitres : sommaire
        if (chapterLinkCount >= 5) {
            return Analysis(PageKind.SUMMARY, host, if (segments.isEmpty()) null else slugFrom(segments), url)
        }
        return Analysis(PageKind.UNKNOWN, host, if (segments.isEmpty()) null else slugFrom(segments), null)
    }

    private fun looksLikeSeries(base: List<String>): Boolean =
        base.any { it.lowercase() in seriesContainers } || base.lastOrNull()?.let { it.contains('-') && it.length >= 4 } == true

    /** Identifiant de série : dernier segment significatif, sans identifiant numérique final. */
    fun slugFrom(base: List<String>): String? {
        val candidates = base.filter { it.lowercase() !in seriesContainers && !numeric.matches(it) }
        val seg = candidates.lastOrNull() ?: return null
        return normalize(seg)
    }

    fun normalize(raw: String): String? {
        var s = raw.lowercase().substringBeforeLast(".htm").substringBeforeLast(".php")
        repeat(2) { s = s.replace(idSuffix, "") }
        val n = s.filter { it.isLetterOrDigit() }
        return n.takeIf { it.length >= 3 }
    }

    /** Deux identifiants désignent-ils la même série ? (préfixe commun : « onepiece » ~ « onepiececolored ») */
    fun sameSeries(a: String?, b: String?): Boolean {
        if (a == null || b == null) return false
        if (a == b) return true
        val (s, l) = if (a.length <= b.length) a to b else b to a
        return s.length >= 5 && l.startsWith(s)
    }

    private fun decode(s: String) = runCatching { java.net.URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    private fun buildUrl(uri: URI?, segments: List<String>): String? {
        if (uri?.scheme == null || uri.host == null) return null
        val port = if (uri.port > 0) ":${uri.port}" else ""
        val path = if (segments.isEmpty()) "/" else "/" + segments.joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") } + "/"
        return "${uri.scheme}://${uri.host}$port$path"
    }
}
