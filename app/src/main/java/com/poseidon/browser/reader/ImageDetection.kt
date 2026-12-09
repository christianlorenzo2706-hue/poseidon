package com.poseidon.browser.reader

/**
 * Image candidate collected from the page DOM by assets/js/reader_extract.js.
 * Dimensions are 0 when unknown (lazy image not loaded yet).
 */
data class ImageCandidate(
    val url: String,
    val naturalWidth: Int = 0,
    val naturalHeight: Int = 0,
    val renderedWidth: Int = 0,
    val renderedHeight: Int = 0,
    /** Inside a container that looks like a reader (id/class: reader, chapter, page, viewer…). */
    val inReader: Boolean = false,
    /** id/class/alt/src look like an ad, logo, avatar, icon… */
    val adHint: Boolean = false,
    /** Real URL came from a lazy-load attribute (data-src, data-lazy-src, srcset…). */
    val lazy: Boolean = false,
    /** Identifier of the parent container (used to keep the main group of pages). */
    val groupKey: String = "",
    val alt: String = ""
) {
    val width get() = if (naturalWidth > 0) naturalWidth else renderedWidth
    val height get() = if (naturalHeight > 0) naturalHeight else renderedHeight
    val hasSize get() = width > 0 && height > 0
}

/** Pure filtering rules for chapter images (unit-tested). */
object ImageDetection {
    const val MIN_LONG_SIDE = 300
    const val MIN_SHORT_SIDE = 150

    fun isSupportedUrl(url: String): Boolean {
        val u = url.trim().lowercase()
        return u.startsWith("https://") || u.startsWith("http://") ||
            (u.startsWith("data:image/") && u.length > 2000) // ignore tiny inline placeholders
    }

    private val placeholderHints = Regex("(?i)(blank|spacer|pixel|placeholder|loading|lazy|transparent)\\.(gif|png|svg|webp)")

    /** Valid, deduplicated candidates in document order (used by the manual picker). */
    fun clean(all: List<ImageCandidate>): List<ImageCandidate> {
        val seen = HashSet<String>()
        return all.filter { c ->
            val key = c.url.substringBefore('#')
            isSupportedUrl(c.url) && !placeholderHints.containsMatchIn(c.url) && seen.add(key)
        }
    }

    fun isLargeEnough(c: ImageCandidate): Boolean {
        if (!c.hasSize) return false
        return maxOf(c.width, c.height) >= MIN_LONG_SIDE && minOf(c.width, c.height) >= MIN_SHORT_SIDE
    }

    private fun isTooSmall(c: ImageCandidate): Boolean =
        c.hasSize && !isLargeEnough(c)

    /**
     * Chapter pages: valid, not ads, large enough (or lazy / in a reader when size is unknown),
     * restricted to the main group of images, in document order.
     */
    fun chapterImages(all: List<ImageCandidate>, isAdHost: (String) -> Boolean = { false }): List<ImageCandidate> {
        val base = clean(all).filter { c ->
            if (isAdHost(c.url)) return@filter false
            if (isTooSmall(c)) return@filter false
            if (c.adHint && !(c.inReader && isLargeEnough(c))) return@filter false
            if (!c.hasSize && !(c.lazy || c.inReader)) return@filter false
            true
        }
        if (base.size <= 1) return base
        // Keep the group (parent container) holding the most pages; a reader container wins.
        val groups = base.groupBy { it.groupKey }
        val best = groups.values.maxWith(compareBy<List<ImageCandidate>>({ g -> g.count { it.inReader } }, { it.size }))
        if (best.size >= 2) return base.filter { it.groupKey == best.first().groupKey }
        val readers = base.filter { it.inReader }
        return if (readers.size >= 2) readers else base
    }

    /** Index of [url] in [images] (ignores fragment and scheme), or -1. */
    fun indexOf(images: List<ImageCandidate>, url: String?): Int {
        if (url.isNullOrBlank()) return -1
        fun n(u: String) = u.substringBefore('#').removePrefix("https:").removePrefix("http:")
        val target = n(url)
        return images.indexOfFirst { n(it.url) == target }
    }

    /** Webtoon (long vertical strips) vs pages: decides the automatic reading mode. */
    fun looksLikeWebtoon(images: List<ImageCandidate>): Boolean {
        val sized = images.filter { it.hasSize }
        if (sized.isEmpty()) return false
        val tall = sized.count { it.height.toFloat() / it.width >= 2f }
        return tall * 2 >= sized.size
    }
}
