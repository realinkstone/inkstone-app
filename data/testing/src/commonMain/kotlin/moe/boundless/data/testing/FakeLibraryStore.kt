package moe.boundless.data.testing

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.common.AppError
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibraryStats
import moe.boundless.core.model.library.libraryKey
import moe.boundless.data.library.TitleMarks

/** What [FakeLibraryStore] keeps per title besides the entry: the maintained counts a test sets. */
internal data class Stored(
    val entry: LibraryEntry,
    val readCount: Int = 0,
    val lastReadAtEpochMillis: Long = 0L,
    val openFraction: Double? = null,
    val estimateAt: Long? = null,
    /** The device keeps no chapter list of the title: an update check asks it once whatever the skip rules say. */
    val lacksChapterList: Boolean = false,
)

/**
 * The state the three fake views of the library share: the saved titles, the shelves, which title is on which shelf and the
 * order the reader gave a shelf. One store behind [FakeLibrary] because a shelf holds titles and a page reads both.
 */
internal class FakeLibraryStore(
    val titleMarks: TitleMarks,
    val clock: () -> Long,
) {
    val titles = MutableStateFlow<Map<SeriesRef, Stored>>(emptyMap())
    val shelfList = MutableStateFlow<List<Category>>(emptyList())
    val shelves = MutableStateFlow<Map<SeriesRef, Set<String>>>(emptyMap())
    val placed = MutableStateFlow<Map<String, List<SeriesRef>>>(emptyMap())
    var nextId: Int = 1

    /** When set, every write fails with this error and changes nothing. */
    var failWith: AppError? = null

    // A tick has no value, so it is not a state: it is not replayed to a late collector and a burst keeps one.
    private val ticks = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Ticks after every write that could change a page, like the database's table notifications. */
    val changes: Flow<Unit> = ticks

    fun tick() {
        ticks.tryEmit(Unit)
    }

    fun rowsInScope(scope: LibraryScope): List<LibraryRow> {
        val filed = shelves.value
        return titles.value.values
            .filter { stored ->
                when (scope) {
                    LibraryScope.All -> true
                    LibraryScope.Uncategorized -> filed[stored.entry.series].isNullOrEmpty()
                    is LibraryScope.Shelf -> scope.categoryId in filed[stored.entry.series].orEmpty()
                }
            }.map(::toRow)
    }

    fun placedKeys(query: LibraryQuery): Map<String, Int> {
        val shelf = (query.scope as? LibraryScope.Shelf) ?: return emptyMap()
        if (query.order !is LibraryOrder.Custom) return emptyMap()
        return placed.value[shelf.categoryId]
            .orEmpty()
            .withIndex()
            .associate { (index, series) -> libraryKey(series) to index }
    }

    fun toRow(stored: Stored): LibraryRow {
        val entry = stored.entry
        return LibraryRow(
            series = entry.series,
            sourceLabel = entry.sourceLabel,
            title = entry.title,
            titleKey = entry.title.lowercase(),
            coverUrl = entry.coverUrl,
            coverHeaders = entry.imageHeaders,
            contentRating = entry.contentRating,
            status = entry.status,
            medium = entry.medium,
            knownChapterCount = entry.knownChapterCount,
            newChapterCount = entry.newChapterCount,
            readCount = stored.readCount,
            unreadCount = LibraryStats.unreadCount(entry.knownChapterCount, stored.readCount),
            progressPermille = LibraryStats.progressPermille(entry.knownChapterCount, stored.readCount, stored.openFraction),
            pinned = entry.pinned,
            trackerScore = entry.trackerScore,
            latestChapterAtEpochMillis = entry.latestChapterAtEpochMillis ?: 0L,
            addedAtEpochMillis = entry.addedAtEpochMillis,
            lastReadAtEpochMillis = stored.lastReadAtEpochMillis,
        )
    }
}
