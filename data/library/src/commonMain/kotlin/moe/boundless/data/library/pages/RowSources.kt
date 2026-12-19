package moe.boundless.data.library.pages

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryRow

/**
 * The rows of an indexed statement. [statement] builds the batch that follows a cursor and is told how many rows to ask for,
 * which is one more than the batch so that the extra row tells whether the table goes on, and [cursorOf] makes the cursor
 * that continues after a row.
 */
internal class IndexedSource(
    private val runner: StatementRunner,
    private val statement: (after: LibraryCursor?, count: Int) -> PageStatement,
    private val cursorOf: (LibraryRow) -> LibraryCursor,
) : RowSource {
    override fun scan(
        after: LibraryCursor?,
        batch: Int,
        accept: (LibraryRow) -> Boolean,
    ): Scan =
        runner.query(statement(after, batch + 1)) { cursor ->
            var delivered = 0
            var last: LibraryRow? = null
            var more = false
            while (cursor.next().value) {
                if (delivered == batch) {
                    more = true
                    break
                }
                val row = PageRows.read(cursor)
                delivered++
                last = row
                if (!accept(row)) {
                    more = cursor.next().value
                    break
                }
            }
            Scan(more, last?.let(cursorOf))
        }
}

/**
 * An ordering made in memory: [ordered] holds the unpinned titles in their final order as light rows, and [fetch] reads the
 * full row of one title by its primary key. A cursor is a position in [ordered], so the batch after it is a slice of keys
 * and only the rows of that slice are fetched.
 */
internal class MemorySource(
    private val ordered: List<LibraryRow>,
    private val fetch: (SeriesRef) -> LibraryRow?,
) : RowSource {
    override fun scan(
        after: LibraryCursor?,
        batch: Int,
        accept: (LibraryRow) -> Boolean,
    ): Scan {
        val start = (after?.position ?: 0).coerceAtLeast(0)
        val end = minOf(ordered.size.toLong(), start.toLong() + batch).toInt()
        var at = start
        while (at < end) {
            val light = ordered[at]
            at++
            val row = fetch(light.series) ?: continue
            if (!accept(row)) break
        }
        if (at == start) return Scan(more = false, cursor = null)
        return Scan(more = at < ordered.size, cursor = LibraryCursor(position = at))
    }
}
