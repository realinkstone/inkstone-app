package moe.boundless.feature.reader.comic.flow

/**
 * The aspect (width over height) of every page that has decoded, per chapter, as the renderers report them with `PageDecoded`.
 * Webtoon detection samples it, and the wide page rule reads it: a page wider than [WIDE_ASPECT] is a scanned spread and the
 * first page never is (it is a cover or a banner). The renderers rotate, zoom or pan a wide page themselves; this is the shared
 * answer the page pairing of the spread slice will ask, so a spread and a single page agree on which pages stand alone.
 * Used on the lane only.
 */
internal class PageAspects {
    private val byChapter = HashMap<String, HashMap<Int, Double>>()

    /** Remembers the aspect of [page] of [chapterId]. A size that is not a positive number says nothing and is dropped. */
    fun record(
        chapterId: String,
        page: Int,
        aspect: Double,
    ) {
        if (!aspect.isFinite() || aspect <= 0.0) return
        byChapter.getOrPut(chapterId) { HashMap() }[page] = aspect
    }

    /** The aspect of [page] of [chapterId], or null before it decoded. */
    fun aspectOf(
        chapterId: String,
        page: Int,
    ): Double? = byChapter[chapterId]?.get(page)

    /** Whether [page] is known to be a wide page. An unknown page is not. */
    fun isWide(
        chapterId: String,
        page: Int,
    ): Boolean = page > 0 && (aspectOf(chapterId, page) ?: return false) > WIDE_ASPECT

    /** Forgets every aspect, for a book that was replaced. */
    fun clear() {
        byChapter.clear()
    }

    /** The one threshold. */
    companion object {
        /** A page above this width over height is a wide page (a scanned double page). */
        const val WIDE_ASPECT: Double = 1.15
    }
}
