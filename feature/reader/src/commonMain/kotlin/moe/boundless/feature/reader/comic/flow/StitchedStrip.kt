package moe.boundless.feature.reader.comic.flow

/**
 * The two rules of a stitched strip (Infinite Scroll) that both renderers draw and must word and judge alike: the text on the
 * divider between two chapters, and which chapter is in view. The holder cannot compute the second itself, because the tops of
 * the chapters are layout, so a renderer asks here and names the answer in `ComicViewport.chapterId`.
 */
public object StitchedStrip {
    /** The text of the divider after the chapter labelled [ended] and before [next]: `End of Chapter 4. Now: Chapter 5.`. */
    public fun dividerText(
        ended: String,
        next: String,
    ): String = "End of $ended. Now: $next."

    /**
     * The index of the chapter in view: the last one whose top is at or above [viewportTop] plus one, so a chapter whose first
     * page just reached the top edge counts. [tops] are the tops of the stitched chapters in reading order, in the same unit as
     * [viewportTop]. The first chapter is in view when none has reached the top yet, and for an empty list the answer is 0.
     */
    public fun chapterInView(
        tops: List<Double>,
        viewportTop: Double,
    ): Int {
        var current = 0
        for (i in tops.indices) {
            if (tops[i] <= viewportTop + TOP_SLACK) current = i
        }
        return current
    }

    /**
     * Where the chapter at [index] runs in a stitched strip, so the dock and the history measure it on its own: from its top, over
     * its height (to the next chapter's top, or the strip's [total] for the last) less what [shown] of it, never below 0. Null for
     * a strip of one chapter, which is the whole strip. [tops] are the tops of the chapters in reading order, in the unit of
     * [total] and [shown]. A renderer reports it in `ComicViewport` and scrolls the scrubber by it, so the two stay inverses.
     */
    public fun chapterRange(
        tops: List<Double>,
        index: Int,
        total: Double,
        shown: Double,
    ): StripChapterRange? {
        if (tops.size < 2 || index !in tops.indices) return null
        val top = tops[index]
        val bottom = if (index + 1 < tops.size) tops[index + 1] else total
        return StripChapterRange(start = top, extent = (bottom - top - shown).coerceAtLeast(0.0))
    }

    // A pixel of slack, so a chapter laid out a rounding error below the edge still counts as reached.
    private const val TOP_SLACK = 1.0
}

/** Where one chapter of a stitched strip runs on the strip's scroll: from [start], over [extent] (0 when it fits the viewport). */
public data class StripChapterRange(
    val start: Double,
    val extent: Double,
)
