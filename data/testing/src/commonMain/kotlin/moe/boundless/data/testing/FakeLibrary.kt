package moe.boundless.data.testing

import moe.boundless.core.common.AppError
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.data.library.CategoryRepository
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.TitleMarks

/**
 * The library and its categories in memory, one object behind [LibraryRepository], [LibraryPages] and [CategoryRepository]
 * because they share state (a shelf holds titles). It orders and filters with `LibraryOrdering`, the reference the database
 * is held to, and applies the chapter count rule of `ChapterCounts`, so a state holder tested against it sees the real semantics.
 *
 * Paging mirrors the database: the first page holds every pinned title and then `limit` others, a later page holds `limit` more,
 * and the cursor is an index a caller hands back untouched. [scanLimit] is the most unpinned rows one call reads (the database
 * reads eight batches), so a test can make a hiding rule give a short page with a cursor.
 */
public class FakeLibrary private constructor(
    private val store: FakeLibraryStore,
    private val pages: FakeLibraryPages,
    private val categories: FakeCategories,
    private val entries: FakeLibraryEntries,
) : LibraryRepository by entries,
    LibraryPages by pages,
    CategoryRepository by categories {
    public constructor(
        titleMarks: TitleMarks = FakeTitleMarks(),
        clock: () -> Long = { 1_000L },
        scanLimit: Int = Int.MAX_VALUE,
    ) : this(FakeLibraryStore(titleMarks, clock), scanLimit)

    private constructor(store: FakeLibraryStore, scanLimit: Int) : this(
        store,
        FakeLibraryPages(store, scanLimit),
        FakeCategories(store),
        FakeLibraryEntries(store),
    )

    /** When set, every write fails with this error and changes nothing. */
    public var failWith: AppError?
        get() = store.failWith
        set(value) {
            store.failWith = value
        }

    /** Calls to [page], to check that a state holder does not ask more often than it should. */
    public val pageCalls: Int get() = pages.pageCalls

    /** Saves [entry] directly, bypassing [add]. Returns the stored record. */
    public fun seed(
        entry: NewLibraryEntry,
        pinned: Boolean = false,
        read: Int = 0,
        lastRead: Long = 0L,
        added: Long = store.clock(),
        newCount: Int = 0,
    ): LibraryEntry {
        val stored = entry.toEntry(added).copy(pinned = pinned, newChapterCount = newCount)
        store.titles.value = store.titles.value + (entry.series to Stored(stored, readCount = read, lastReadAtEpochMillis = lastRead))
        if (entry.categoryIds.isNotEmpty()) store.shelves.value = store.shelves.value + (entry.series to entry.categoryIds)
        store.tick()
        return stored
    }

    /** Says the device keeps no chapter list of [series], as a title the update check has not yet asked. */
    public fun lacksChapterList(series: SeriesRef) {
        val stored = store.titles.value[series] ?: return
        store.titles.value = store.titles.value + (series to stored.copy(lacksChapterList = true))
        store.tick()
    }

    /** Every saved title, for a fake that needs to look across them, such as the linked sources. */
    public fun savedEntries(): List<LibraryEntry> =
        store.titles.value.values
            .map { it.entry }

    /** Sets the read count and last read time a read mark or a history write would have maintained. */
    public fun setReadStats(
        series: SeriesRef,
        readCount: Int,
        lastReadAtEpochMillis: Long = 0L,
        openFraction: Double? = null,
    ) {
        val stored = store.titles.value[series] ?: return
        store.titles.value =
            store.titles.value +
            (series to stored.copy(readCount = readCount, lastReadAtEpochMillis = lastReadAtEpochMillis, openFraction = openFraction))
        store.tick()
    }
}
