package moe.boundless.feature.reader.sheets.pages

/** Where the chapter of the Pages tab stands among the chapters the sheet lists: "3 of 40" and the chapters either side. */
internal data class PagesStepper(
    /** The place from 1, counting the listed chapters up to and including this one. */
    val position: Int,
    val count: Int,
    /** The listing place of the listed chapter before, or null at the start. */
    val previous: Int?,
    /** The listing place of the listed chapter after, or null at the end. */
    val next: Int?,
)

/** The stepper of the Pages tab (ported from `_neighbour` and `_pagesStepper`). Pure. */
internal object PagesNeighbours {
    /**
     * [listed] is the places the sheet lists in reading order with Hide Read and the search ignored, and [at] the place the tab is
     * on. The tab may stand on a chapter the merge of repeated numbers left out of [listed], so the position counts the places up
     * to it and the neighbours are the nearest listed places either side.
     */
    fun of(
        listed: List<Int>,
        at: Int,
    ): PagesStepper =
        PagesStepper(
            position = listed.count { it <= at },
            count = listed.size,
            previous = listed.lastOrNull { it < at },
            next = listed.firstOrNull { it > at },
        )
}
