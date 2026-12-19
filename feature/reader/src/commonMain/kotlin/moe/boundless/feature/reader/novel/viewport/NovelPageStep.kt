package moe.boundless.feature.reader.novel.viewport

/** What one step forward or back through a novel comes to. */
internal enum class NovelMove {
    /** A paged novel turns to the next or the previous page. */
    Turn,

    /** A scrolling novel moves most of a viewport. */
    Scroll,

    /** The step is off the end of the text: the chapter changes. */
    Chapter,

    /** There is nowhere to go. */
    Nothing,
}

/**
 * The decision of a step through a novel (ported from `_advanceByKeyboard` and `_advancePaged`, which every page turn of the
 * Flutter prose reader goes through: a tap zone, a key, a volume key and a menu item). Forward off the last page or the end of
 * the scroll goes on to the next chapter, also from the last chapter, which finishes it. Back off the first page or the top goes
 * to the end of the chapter before, and does nothing in the first one. Pure.
 */
internal object NovelPageStep {
    /** A paged step from [page] of [pageCount]. */
    fun paged(
        forward: Boolean,
        page: Int,
        pageCount: Int,
        hasPrevious: Boolean,
    ): NovelMove =
        if (forward) {
            if (page < pageCount - 1) NovelMove.Turn else NovelMove.Chapter
        } else {
            when {
                page > 0 -> NovelMove.Turn
                hasPrevious -> NovelMove.Chapter
                else -> NovelMove.Nothing
            }
        }

    /** A scrolling step from [offset] of [extent] (the most the text can scroll, 0 when it fits). */
    fun scrolled(
        forward: Boolean,
        offset: Double,
        extent: Double,
        hasPrevious: Boolean,
    ): NovelMove =
        if (forward) {
            if (extent <= 0.0 || offset >= extent - END_SLACK) NovelMove.Chapter else NovelMove.Scroll
        } else {
            when {
                offset > 0.0 -> NovelMove.Scroll
                hasPrevious -> NovelMove.Chapter
                else -> NovelMove.Nothing
            }
        }

    /** The share of a viewport a scrolling step moves (the Flutter reader's 0.9). */
    const val VIEWPORT_SHARE: Double = 0.9

    /** A scroll within this many points of the extent is at the end (the Flutter reader's "pixels >= max - 1"). */
    const val END_SLACK: Double = 1.0
}
