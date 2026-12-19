package moe.boundless.feature.reader.comic.input

import kotlin.math.abs
import kotlin.math.ceil

/** What one forward or back step of a paged comic does. */
internal enum class PagedMove {
    /** Another cell lies that way: the renderer turns to it. */
    Turn,

    /** The step is off the first or last cell: the chapter changes. */
    Chapter,
}

/** The decision of a paged step (the Flutter `_pagedStep`, past the pan of a tall page, which the renderer does: see [PagedPan]). */
internal object PagedStep {
    /**
     * Forward turns while a cell follows the one at [cell] of [cellCount], and goes on to the next chapter off the last one; back
     * does the same off the first. A chapter with no cells has nothing to turn to, so both steps change the chapter, as the Flutter
     * reader does with a chapter that has no pages.
     */
    fun decide(
        forward: Boolean,
        cell: Int,
        cellCount: Int,
    ): PagedMove =
        if (forward) {
            if (cell < cellCount - 1) PagedMove.Turn else PagedMove.Chapter
        } else {
            if (cell > 0) PagedMove.Turn else PagedMove.Chapter
        }
}

/**
 * The pan of a page that is taller than its cell, which a step does before it turns the page (the Flutter `_panTallPage`). The
 * holder cannot see the page's height or the pan, so it sends one `TurnPage` and the renderer applies this rule to the page it
 * shows: while this gives an offset the page pans to it, and only when it gives none does the renderer turn the page. Both
 * renderers use one rule so a tall page is read in the same steps everywhere.
 */
public object PagedPan {
    /** The most one step pans, as a share of the viewport height, so a step never lands on a sliver. */
    public const val MAX_STEP_SHARE: Double = 0.8

    /** A page overflowing by less than this is not panned, and a step shorter than it is not a step. */
    public const val MIN_PAN: Double = 1.0

    /**
     * The offset a pan step leads to, or null when the page has nothing left to pan that way. [overflow] is how much taller than the
     * viewport the page is, [offset] how far down it is panned now (0 to [overflow]), [viewportHeight] the height of the viewport.
     * The steps are even, the least number of them that keeps each at most [MAX_STEP_SHARE] of the viewport.
     */
    public fun nextOffset(
        overflow: Double,
        offset: Double,
        viewportHeight: Double,
        forward: Boolean,
    ): Double? {
        if (overflow < MIN_PAN || viewportHeight <= 0.0) return null
        val steps = ceil(overflow / (viewportHeight * MAX_STEP_SHARE))
        val step = overflow / steps
        val target = (if (forward) offset + step else offset - step).coerceIn(0.0, overflow)
        return if (abs(target - offset) < MIN_PAN) null else target
    }
}
