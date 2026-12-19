package moe.boundless.core.model.reader

/** Which part of a page a cell shows. A page split in two is read as a left cell and a right cell. */
public enum class PageHalf {
    Whole,
    Left,
    Right,
}

/** One cell of a paged layout: the pages it holds (one, or two side by side) and the half of the page it shows when a wide page was split. */
public data class SpreadCell(
    val pages: List<Int>,
    val half: PageHalf = PageHalf.Whole,
) {
    /** The first page of the cell, the one it reports. */
    val firstPage: Int get() = pages.first()
}

/**
 * Which pages share a cell in a paged comic: the dual page spread, the cover that stays alone, a scanned double page that stands
 * alone (or is split in two). Pure, so both platforms group the same way; each feeds it what it has learned of the pages so far and
 * asks again when a wide page turns up.
 */
public object SpreadPlanner {
    /** The narrowest landscape window the tablet default pairs in: a window with room for two pages. */
    public const val DEFAULT_SPREAD_MIN_WIDTH_DP: Double = 900.0

    /**
     * Whether a window counts as landscape for pairing. A window wider than tall always does. A near square window split by a vertical
     * fold or hinge counts too when [foldableEnabled] is on. A horizontal fold and a cutout never count.
     */
    public fun windowCountsAsLandscape(
        width: Double,
        height: Double,
        verticalFold: Boolean,
        foldableEnabled: Boolean,
    ): Boolean = width > height || (foldableEnabled && verticalFold)

    /**
     * Whether two pages show side by side. Only the two horizontal paged layouts pair. Landscape pairs in a landscape window, and a
     * tablet that never chose waits for [DEFAULT_SPREAD_MIN_WIDTH_DP] of room.
     */
    public fun pairs(
        readingMode: ComicReadingMode,
        spread: DualPageSpread,
        spreadIsDefault: Boolean,
        widthDp: Double,
        heightDp: Double,
        verticalFold: Boolean,
        foldableEnabled: Boolean,
    ): Boolean {
        if (!readingMode.isHorizontalPaged) return false
        return when (spread) {
            DualPageSpread.Off -> {
                false
            }

            DualPageSpread.Always -> {
                true
            }

            DualPageSpread.Landscape -> {
                windowCountsAsLandscape(widthDp, heightDp, verticalFold, foldableEnabled) &&
                    (!spreadIsDefault || widthDp >= DEFAULT_SPREAD_MIN_WIDTH_DP)
            }
        }
    }

    /**
     * The cells of a chapter of [pageCount] pages. With [pairing] on, [separateFirstPage] keeps page 0 alone and the rest pair in order,
     * except that a wide page ([isWide], false while its shape is not known yet) stands alone and ends the pair before it. With
     * pairing off and [splitWide] on, a wide page other than the first becomes two cells, the half read first first ([rtl] reads the
     * right half first). Otherwise every page is a cell.
     */
    public fun cells(
        pageCount: Int,
        pairing: Boolean,
        separateFirstPage: Boolean,
        splitWide: Boolean,
        rtl: Boolean,
        isWide: (Int) -> Boolean,
    ): List<SpreadCell> {
        if (pageCount <= 0) return emptyList()
        val cells = ArrayList<SpreadCell>(pageCount)
        if (pairing) {
            var i = 0
            if (separateFirstPage) {
                cells += SpreadCell(listOf(0))
                i = 1
            }
            while (i < pageCount) {
                if (i + 1 < pageCount && !isWide(i) && !isWide(i + 1)) {
                    cells += SpreadCell(listOf(i, i + 1))
                    i += 2
                } else {
                    cells += SpreadCell(listOf(i))
                    i += 1
                }
            }
            return cells
        }
        for (page in 0 until pageCount) {
            if (splitWide && page != 0 && isWide(page)) {
                val first = if (rtl) PageHalf.Right else PageHalf.Left
                val second = if (rtl) PageHalf.Left else PageHalf.Right
                cells += SpreadCell(listOf(page), first)
                cells += SpreadCell(listOf(page), second)
            } else {
                cells += SpreadCell(listOf(page))
            }
        }
        return cells
    }

    /** The first cell that holds [page], or the nearest cell for a page out of range, or 0 when there are no cells. */
    public fun cellOfPage(
        cells: List<SpreadCell>,
        page: Int,
    ): Int {
        if (cells.isEmpty()) return 0
        val found = cells.indexOfFirst { page in it.pages }
        return if (found >= 0) found else page.coerceIn(0, cells.lastIndex)
    }

    /** The label of a cell for the page counter: "5" for a lone page and "3-4" for a pair. [pages] are the cell's page numbers from 1. */
    public fun pageLabel(cell: SpreadCell): String =
        if (cell.pages.size ==
            2
        ) {
            "${cell.pages.first() + 1}-${cell.pages.last() + 1}"
        } else {
            "${cell.pages.first() + 1}"
        }
}
