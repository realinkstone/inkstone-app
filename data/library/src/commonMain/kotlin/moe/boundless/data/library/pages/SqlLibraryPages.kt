package moe.boundless.data.library.pages

import app.cash.sqldelight.Query
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryOrdering
import moe.boundless.core.model.library.LibraryPage
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibrarySourceOption
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.library.libraryKey
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.TitleMarks
import kotlin.concurrent.Volatile

/**
 * [LibraryPages] over the saved titles table (design sections 6 and 7.4). An order with an index is a keyset page of that
 * index built by [LibraryPageSql]; the orderings with none (reading progress, a shuffle, a shelf's own order) and the
 * Downloaded and Tracked chips are made in memory from a light list of the scope and paged by position. Both end in the same
 * refine loop, which fills a page against the visibility rule in bounded batches.
 *
 * The statements are run on [driver] and a transaction is taken from [database], so the two must be the same database: the
 * graph builds one from the other. Everything runs on the injected io dispatcher and nothing is thrown out of the module: a
 * database that refuses gives an [Outcome.Failure] and a line in the [ErrorLog].
 */
internal class SqlLibraryPages(
    private val driver: SqlDriver,
    private val database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
    private val titleMarks: TitleMarks,
    private val probe: KeysetProbe = KeysetProbe(driver),
    ids: StatementIds = StatementIds(),
) : LibraryPages {
    private val runner = StatementRunner(driver, ids)

    // Decided once, on the first page of the process; two threads that race both ask and get the same answer.
    @Volatile
    private var keysetForm: KeysetForm? = null

    // No value behind a tick, so nothing is compared or kept. The channel is conflated, so a burst of writes does not queue
    // ticks, and collecting emits nothing.
    override val changes: Flow<Unit> =
        callbackFlow {
            val listener = Query.Listener { trySend(Unit) }
            driver.addListener(*WATCHED_TABLES, listener = listener)
            awaitClose { driver.removeListener(*WATCHED_TABLES, listener = listener) }
        }.conflate()

    override suspend fun page(
        query: LibraryQuery,
        after: LibraryCursor?,
        limit: Int,
        visibility: LibraryVisibility,
    ): Outcome<LibraryPage> {
        // A first page asked for no rows still has to move on, so a limit below one reads as one.
        val wanted = limit.coerceAtLeast(1)
        val chipKeys = chipKeys(query)
        if (chipKeys != null && chipKeys.isEmpty()) return Outcome.Success(LibraryPage(emptyList(), next = null))
        val order = query.order
        return read("reading a page of the library") {
            if (chipKeys == null && order is LibraryOrder.By) {
                indexedPage(query, order, after, wanted, visibility)
            } else {
                memoryPage(query, after, wanted, visibility, chipKeys)
            }
        }
    }

    override suspend fun continueReading(
        limit: Int,
        visibility: LibraryVisibility,
    ): Outcome<List<LibraryRow>> {
        if (limit <= 0) return Outcome.Success(emptyList())
        return read("reading the titles to continue") {
            val form = keysetForm()
            val source =
                IndexedSource(
                    runner = runner,
                    statement = { after, count -> LibraryPageSql.continueRail(form, after, count) },
                    cursorOf = SortIndex.LastRead::cursorOf,
                )
            RefineLoop.fill(source, after = null, limit = limit, visibility = visibility, lead = emptyList()).rows
        }
    }

    override suspend fun sourceOptions(): Outcome<List<LibrarySourceOption>> =
        read("reading the sources of the library") {
            database.libraryEntryEntityQueries
                .selectSourceOptions()
                .executeAsList()
                .map { LibrarySourceOption(sourceId = it.sourceId, label = it.sourceLabel, titleCount = it.titleCount.toInt()) }
        }

    override suspend fun rows(series: Collection<SeriesRef>): Outcome<List<LibraryRow>> =
        read("reading titles of the library") {
            database.transactionWithResult { series.mapNotNull(::fetch) }
        }

    // The Downloaded and Tracked chips and the Bookmarked filter are sets of keys from the slices that own those facts; the other
    // chips are SQL. A chip and the filter together keep the titles in both.
    private suspend fun chipKeys(query: LibraryQuery): Set<String>? {
        val chip =
            when (query.progress) {
                LibraryProgressFilter.Downloaded -> titleMarks.downloaded().mapTo(HashSet()) { libraryKey(it) }
                LibraryProgressFilter.Tracked -> titleMarks.tracked().mapTo(HashSet()) { libraryKey(it) }
                else -> null
            }
        if (!query.filters.bookmarkedOnly) return chip
        val starred = titleMarks.bookmarked().mapTo(HashSet()) { libraryKey(it) }
        return if (chip == null) starred else chip.intersect(starred)
    }

    private fun indexedPage(
        query: LibraryQuery,
        order: LibraryOrder.By,
        after: LibraryCursor?,
        limit: Int,
        visibility: LibraryVisibility,
    ): LibraryPage {
        val index = SortIndex.of(order.key)
        val direction = Direction.of(order.descending)
        val form = keysetForm()
        val lead = if (after == null) pinnedRows(query, order, visibility) else emptyList()
        val source =
            IndexedSource(
                runner = runner,
                statement = { cursor, count -> LibraryPageSql.page(query, index, direction, form, cursor, count) },
                cursorOf = index::cursorOf,
            )
        return RefineLoop.fill(source, after, limit, visibility, lead)
    }

    // The pinned titles are few and come from the partial index; the reference ordering puts them in the order of the sort.
    private fun pinnedRows(
        query: LibraryQuery,
        order: LibraryOrder,
        visibility: LibraryVisibility,
    ): List<LibraryRow> {
        val pinned = runner.query(LibraryPageSql.pinned(query)) { cursor -> readAll(cursor) { PageRows.read(cursor) } }
        return LibraryOrdering.sort(pinned, order).filter { visibility.isVisible(it) }
    }

    private fun memoryPage(
        query: LibraryQuery,
        after: LibraryCursor?,
        limit: Int,
        visibility: LibraryVisibility,
        chipKeys: Set<String>?,
    ): LibraryPage =
        database.transactionWithResult {
            val order = query.order
            val placed = HashMap<String, Int>()
            val light =
                runner.query(
                    LibraryPageSql.light(query, order),
                ) { cursor -> readAll(cursor) { PageRows.readLight(cursor, order, placed) } }
            val candidates = if (chipKeys == null) light else light.filter { it.key in chipKeys }
            val ordered = LibraryOrdering.sort(candidates, order, placed)
            val unpinned = ordered.filter { !it.pinned }
            val lead =
                if (after == null) {
                    ordered
                        .asSequence()
                        .filter { it.pinned }
                        .mapNotNull { fetch(it.series) }
                        .filter { visibility.isVisible(it) }
                        .toList()
                } else {
                    emptyList()
                }
            RefineLoop.fill(MemorySource(unpinned, ::fetch), after, limit, visibility, lead)
        }

    private fun fetch(series: SeriesRef): LibraryRow? =
        runner.query(LibraryPageSql.byKey(series)) { cursor -> if (cursor.next().value) PageRows.read(cursor) else null }

    private fun keysetForm(): KeysetForm = keysetForm ?: probe.detect().also { keysetForm = it }

    private suspend fun <T> read(
        what: String,
        block: () -> T,
    ): Outcome<T> =
        withContext(dispatchers.io) {
            try {
                Outcome.Success(block())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                errorLog.record("The library could not do this: $what. ${failure.message.orEmpty()}".trim(), LogLevel.Error)
                Outcome.Failure(AppError.Storage(READ_FAILURE))
            }
        }

    private inline fun <T> readAll(
        cursor: SqlCursor,
        map: () -> T,
    ): List<T> {
        val out = ArrayList<T>()
        while (cursor.next().value) out += map()
        return out
    }

    private companion object {
        /** The sentence a screen shows when the database refuses a read. The detail goes to the log. */
        const val READ_FAILURE: String = "Your library could not be read. Try again."

        /** What a page can show: the titles, the shelves and which title is on which. */
        val WATCHED_TABLES: Array<String> = arrayOf("libraryEntryEntity", "libraryCategoryEntity", "libraryEntryCategoryEntity")
    }
}
