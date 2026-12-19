package moe.boundless.core.model.reader

/**
 * The share of a paged chapter a cell stands for, and the cell a share stands for. One rule for every platform, because the
 * number is what the history stores and what the scrubber, a jump and a resume turn back into a page: if one renderer wrote
 * `(cell + 1) / count` and another `cell / (count - 1)`, a position written on a phone would land a page off on a tablet.
 *
 * The first cell is 0 and the last is 1, so cell 4 of 20 is `4 / 19` (ported from `_currentProgressFraction` and the scrubber of
 * the Flutter comic screen). A chapter with one cell has nothing to measure and is 0. The cell is the page until the dual page
 * spread slice pairs pages, when a cell holds two.
 */
public object PagedProgress {
    /** The share of the chapter at [cell] of [cellCount] cells, 0 to 1. A cell out of range is held to the nearest end. */
    public fun fractionOf(
        cell: Int,
        cellCount: Int,
    ): Double = if (cellCount <= 1) 0.0 else cell.coerceIn(0, cellCount - 1).toDouble() / (cellCount - 1)

    /**
     * The cell [fraction] stands for, the inverse of [fractionOf]: the scrubber, a resume and a jump land here. It rounds half up
     * like the Dart `round`, not half to even, so 0.5 of 4 cells is cell 2 on both platforms.
     */
    public fun cellOf(
        fraction: Double,
        cellCount: Int,
    ): Int {
        if (cellCount <= 1 || fraction.isNaN()) return 0
        return (fraction.coerceIn(0.0, 1.0) * (cellCount - 1) + HALF).toInt().coerceIn(0, cellCount - 1)
    }

    /**
     * The share the next chapter's lookahead is judged by. A chapter of one cell is already at its end, so the lookahead may
     * start at once (the Flutter paged prefetch treats it as 1), where the position written to the history stays 0.
     */
    public fun prefetchFractionOf(
        cell: Int,
        cellCount: Int,
    ): Double = if (cellCount <= 1) 1.0 else fractionOf(cell, cellCount)

    private const val HALF = 0.5
}
