package moe.boundless.data.library.pages

import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryPage
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibraryVisibility

/** What one scan of a [RowSource] found: whether rows remain after the last one it handed over, and the cursor after that row. */
internal class Scan(
    val more: Boolean,
    val cursor: LibraryCursor?,
)

/** An ordered run of rows that can be read in batches from a cursor. */
internal interface RowSource {
    /**
     * Hands rows after [after] to [accept], in order, until it answers false, [batch] rows were handed over or no row is left.
     * [Scan.more] is true when a row remains after the last one handed over, so a page that ends exactly at the end of the
     * data is the last page. [Scan.cursor] is the cursor after the last row handed over, null when none was.
     */
    fun scan(
        after: LibraryCursor?,
        batch: Int,
        accept: (LibraryRow) -> Boolean,
    ): Scan
}

/**
 * The refine loop of design 7.4. A visibility rule drops rows after the database has ordered them, so a page that comes up
 * short reads the next batch from the cursor of the last row it scanned, until the page is full or the data ends, at most
 * [MAX_BATCHES] batches of [MIN_BATCH] rows or twice the page. A call therefore reads a bounded number of rows, and the cursor
 * it returns is always past the one it was given, which is what ends a holder's ask-again loop.
 */
internal object RefineLoop {
    /** The least a batch reads once a rule can hide rows. */
    const val MIN_BATCH: Int = 120

    /** The most batches one call reads. */
    const val MAX_BATCHES: Int = 8

    /** The size of a batch: exactly the page while nothing can be hidden, so the common call is one short read. */
    fun batchSize(
        limit: Int,
        visibility: LibraryVisibility,
    ): Int = if (visibility === LibraryVisibility.All) limit else maxOf(limit * 2, MIN_BATCH)

    /**
     * Fills a page of [limit] visible rows from [source] after [after], behind the [lead] rows (the pinned titles of a first
     * page, already filtered). The cursor is null only when the data has ended.
     */
    fun fill(
        source: RowSource,
        after: LibraryCursor?,
        limit: Int,
        visibility: LibraryVisibility,
        lead: List<LibraryRow>,
    ): LibraryPage {
        val batch = batchSize(limit, visibility)
        val rows = ArrayList<LibraryRow>(lead.size + limit)
        rows += lead
        var kept = 0
        var cursor = after
        var batches = 0
        while (batches < MAX_BATCHES) {
            batches++
            val scan =
                source.scan(cursor, batch) { row ->
                    if (visibility.isVisible(row)) {
                        rows += row
                        kept++
                    }
                    kept < limit
                }
            if (!scan.more) return LibraryPage(rows, next = null)
            cursor = scan.cursor ?: return LibraryPage(rows, next = null)
            if (kept >= limit) break
        }
        return LibraryPage(rows, cursor)
    }
}
