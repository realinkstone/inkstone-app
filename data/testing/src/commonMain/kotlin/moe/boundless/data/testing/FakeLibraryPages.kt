package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryOrdering
import moe.boundless.core.model.library.LibraryPage
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibrarySourceOption
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.library.libraryKey
import moe.boundless.data.library.LibraryPages

/**
 * The lists of the Library tab over a [FakeLibraryStore], ordered and filtered by [LibraryOrdering], the reference the database
 * is held to. The cursor is an index into the ordered unpinned titles, which a caller hands back untouched.
 *
 * Like the database, one call reads a bounded number of rows: [scanLimit] stands for the eight batches of the real page, so a
 * visibility rule that hides many titles gives a short page, even an empty one, with a cursor. The default reads everything.
 */
internal class FakeLibraryPages(
    private val store: FakeLibraryStore,
    private val scanLimit: Int,
) : LibraryPages {
    /** Calls to [page], to check that a state holder does not ask more often than it should. */
    var pageCalls: Int = 0
        private set

    override val changes: Flow<Unit> = store.changes

    override suspend fun page(
        query: LibraryQuery,
        after: LibraryCursor?,
        limit: Int,
        visibility: LibraryVisibility,
    ): Outcome<LibraryPage> {
        pageCalls++
        store.failWith?.let { return Outcome.Failure(it) }
        val downloaded = store.titleMarks.downloaded().mapTo(HashSet()) { libraryKey(it) }
        val tracked = store.titleMarks.tracked().mapTo(HashSet()) { libraryKey(it) }
        val bookmarked = store.titleMarks.bookmarked().mapTo(HashSet()) { libraryKey(it) }
        // A chip about a fact no slice has stored yet matches nothing: the database does not read the table for it either.
        if ((query.progress == LibraryProgressFilter.Downloaded && downloaded.isEmpty()) ||
            (query.progress == LibraryProgressFilter.Tracked && tracked.isEmpty()) ||
            (query.filters.bookmarkedOnly && bookmarked.isEmpty())
        ) {
            return Outcome.Success(LibraryPage(emptyList(), next = null))
        }
        val matching =
            store
                .rowsInScope(query.scope)
                .filter { LibraryOrdering.matches(query.progress, it, downloaded, tracked) }
                .filter { LibraryOrdering.matches(query.filters, it, bookmarked) }
                .filter { LibraryOrdering.matchesSearch(it, query.search, query.alsoMatching) }
        val ordered = LibraryOrdering.sort(matching, query.order, store.placedKeys(query))
        val others = ordered.filter { !it.pinned }
        val rows = ArrayList<LibraryRow>()
        if (after == null) ordered.filterTo(rows) { it.pinned && visibility.isVisible(it) }
        var position = after?.position ?: 0
        var scanned = 0
        var taken = 0
        while (position < others.size && taken < limit && scanned < scanLimit) {
            val row = others[position++]
            scanned++
            if (visibility.isVisible(row)) {
                rows += row
                taken++
            }
        }
        val next = if (position < others.size) LibraryCursor(position = position) else null
        return Outcome.Success(LibraryPage(rows, next))
    }

    override suspend fun continueReading(
        limit: Int,
        visibility: LibraryVisibility,
    ): Outcome<List<LibraryRow>> {
        store.failWith?.let { return Outcome.Failure(it) }
        val rows = store.rowsInScope(LibraryScope.All).filter { visibility.isVisible(it) }
        return Outcome.Success(LibraryOrdering.continueReading(rows, limit))
    }

    override suspend fun sourceOptions(): Outcome<List<LibrarySourceOption>> {
        val bySource =
            store.titles.value.values
                .groupBy { it.entry.series.sourceId }
        val options =
            bySource
                .map { (id, list) -> LibrarySourceOption(id, list.first().entry.sourceLabel, list.size) }
                .sortedWith(compareByDescending<LibrarySourceOption> { it.titleCount }.thenBy { it.sourceId })
        return Outcome.Success(options)
    }

    override suspend fun rows(series: Collection<SeriesRef>): Outcome<List<LibraryRow>> =
        Outcome.Success(
            series.mapNotNull {
                store.titles.value[it]?.let(store::toRow)
            },
        )
}
