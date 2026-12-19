package moe.boundless.data.library

import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import kotlin.time.Clock
import kotlin.time.Instant

/** A real in-memory database with the production schema, and the helpers the library tests share. */
internal class LibraryDb(
    val driver: SqlDriver = createInMemoryDriver(),
) {
    val database = BoundlessDatabase(driver)

    /** Saves a title the way the repository will: counts start at zero and the total is [known]. */
    fun save(
        series: SeriesRef,
        known: Int? = null,
        title: String = "Title ${series.mangaId}",
    ) {
        database.libraryEntryEntityQueries.insertEntry(
            sourceId = series.sourceId,
            mangaId = series.mangaId,
            sourceLabel = series.sourceId,
            title = title,
            titleKey = title.lowercase(),
            subtitle = null,
            coverUrl = null,
            imageHeadersJson = null,
            genresJson = "[]",
            contentRating = null,
            status = null,
            medium = null,
            knownChapterCount = known?.toLong() ?: -1L,
            newChapterCount = 0L,
            pinned = 0L,
            trackerScore = -1.0,
            latestChapterAtEpochMillis = 0L,
            addedAtEpochMillis = 1L,
            updatedAtEpochMillis = 1L,
            readCount = 0L,
            unreadCount = (known ?: 0).toLong(),
            lastReadAtEpochMillis = 0L,
            progressPermille = null,
            lastCheckedAtEpochMillis = 0L,
        )
    }

    /** Writes a history row, as the recorder will. */
    fun opened(
        series: SeriesRef,
        chapterId: String,
        number: Double?,
        at: Long,
        progress: Double = 0.0,
        label: String = "Chapter $chapterId",
    ) {
        database.readingHistoryEntityQueries.insertEntry(
            sourceId = series.sourceId,
            mangaId = series.mangaId,
            chapterId = chapterId,
            sourceLabel = series.sourceId,
            title = "Title ${series.mangaId}",
            subtitle = label,
            chapterIndex = 0L,
            chapterNumber = number,
            progressFraction = progress,
            timeReadMs = 0L,
            isNovel = 0L,
            timestampEpochMillis = at,
            updatedAtEpochMillis = at,
            coverUrl = null,
            contentRating = null,
        )
    }

    /** Counts the notifications a watcher of the three tables a Library page reads would get (`LibraryPages.changes`). */
    fun watchLibraryTables(): () -> Int {
        var ticks = 0
        driver.addListener("libraryEntryEntity", "libraryCategoryEntity", "libraryEntryCategoryEntity", listener = { ticks++ })
        return { ticks }
    }

    fun close() = driver.close()
}

/** Every dispatcher is the test dispatcher, so a flow test controls time. */
internal fun testDispatchers(dispatcher: CoroutineDispatcher = StandardTestDispatcher()): DispatcherProvider =
    object : DispatcherProvider {
        override val io: CoroutineDispatcher = dispatcher
        override val default: CoroutineDispatcher = dispatcher
        override val main: CoroutineDispatcher = dispatcher
    }

internal class FixedClock(
    private var millis: Long = 1_000L,
) : Clock {
    override fun now(): Instant = Instant.fromEpochMilliseconds(millis)

    fun advanceTo(value: Long) {
        millis = value
    }
}
