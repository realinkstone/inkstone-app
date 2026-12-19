@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.data.library.history

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.turbine.ReceiveTurbine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import migrations.ReadingHistoryEntity
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.HistoryRemoval
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.FixedClock
import moe.boundless.data.library.LibraryDb
import moe.boundless.data.library.entries.FlakyDriver
import moe.boundless.data.library.sql.SqlReadMarks
import moe.boundless.data.library.testDispatchers
import moe.boundless.data.testing.FakeIncognitoSession
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * The real history over the production schema in memory, with one dispatcher for everything it runs on, a clock a test moves,
 * an error log a test reads and a [FlakyDriver] between it and SQLite so a test can make the n-th write fail.
 */
internal class HistoryEnv(
    dispatcher: CoroutineDispatcher,
    startAt: Long = 10_000L,
    cap: Long = MAX_HISTORY_ROWS,
) {
    val sqlite: SqlDriver = createInMemoryDriver()
    val driver = FlakyDriver(sqlite)
    val db = LibraryDb(driver)
    val clock = FixedClock(startAt)
    val log = InMemoryErrorLog()
    val incognito = FakeIncognitoSession()
    val history = SqlReadingHistory(db.database, testDispatchers(dispatcher), log, clock, incognito, cap)
    val marks = SqlReadMarks(db.database, testDispatchers(dispatcher), clock)

    private val rows get() = db.database.readingHistoryEntityQueries
    private val bankQueries get() = db.database.historyBankEntityQueries

    /** Records a session of [series] at the current time, or at [at] when given, expecting the write to go through. */
    suspend fun open(
        series: SeriesRef,
        chapterId: String,
        number: Double? = null,
        at: Long? = null,
        progress: Double = 0.5,
        rating: ContentRating? = null,
        label: String = "Chapter $chapterId",
    ) {
        if (at != null) clock.advanceTo(at)
        history.record(session(series, chapterId, number, progress, rating, label)).value()
    }

    /** Adds reading time to a chapter, expecting the write to go through. */
    suspend fun read(
        series: SeriesRef,
        chapterId: String,
        ms: Long,
    ): Long? = history.addReadingTime(ChapterRef(series, chapterId), ms, sourceAlwaysIncognito = false).value()

    /** The stored row of a chapter, or null. */
    fun row(
        series: SeriesRef,
        chapterId: String,
    ): ReadingHistoryEntity? = rows.selectOne(series.sourceId, series.mangaId, chapterId).executeAsOneOrNull()

    fun rowCount(): Long = rows.countAll().executeAsOne()

    /** The chapter ids on disk, newest first. */
    fun chapterIds(): List<String> = rows.selectAllRecent().executeAsList().map { it.chapterId }

    fun bank(): Long = bankQueries.selectBank().executeAsOne()

    /** The reading time held by the rows, straight from the table. */
    fun rowTime(): Long = rows.sumTimeRead().executeAsOne()

    /** What the statistics would read: the rows plus the bank, straight from the tables. */
    fun total(): Long = rowTime() + bank()

    /** The stored maintained columns of a saved title. */
    fun entry(series: SeriesRef) =
        db.database.libraryEntryEntityQueries
            .selectByKey(series.sourceId, series.mangaId)
            .executeAsOne()

    /** Every stored cell of the history and the bank, to compare a state before and after a call that must change nothing. */
    fun snapshot(): List<Any?> = rows.selectAllRecent().executeAsList() + bank()

    /** Counts what a watcher of the history, bank and library tables would hear. */
    fun watch(): () -> Int {
        var ticks = 0
        sqlite.addListener("readingHistoryEntity", "historyBankEntity", "libraryEntryEntity", listener = { ticks++ })
        return { ticks }
    }

    /** Inserts [count] history rows in one statement: chapters `c0..`, one hour apart ending at [lastAt], each with [ms] of time. */
    fun seedRows(
        count: Int,
        ms: Long = 1L,
        lastAt: Long = 100_000_000_000L,
        titles: Int = count,
    ) {
        sqlite.execute(
            null,
            """
            WITH RECURSIVE n(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < ${count - 1})
            INSERT INTO readingHistoryEntity (
                sourceId, mangaId, chapterId, sourceLabel, title, subtitle, chapterIndex, chapterNumber, progressFraction,
                timeReadMs, isNovel, timestampEpochMillis, updatedAtEpochMillis
            )
            SELECT 'src', 'm' || (i % $titles), 'c' || i, 'Source', 'Title', 'Chapter', i, i, 0.5, $ms, 0,
                   $lastAt - (($count - 1 - i) * 3600000), $lastAt - (($count - 1 - i) * 3600000)
            FROM n
            """.trimIndent(),
            0,
        )
    }

    fun close() = sqlite.close()
}

/** Runs [block] against a fresh [HistoryEnv] on the scheduler of this test, and closes the database after it. */
internal suspend fun TestScope.withHistory(
    startAt: Long = 10_000L,
    cap: Long = MAX_HISTORY_ROWS,
    block: suspend HistoryEnv.() -> Unit,
) {
    val env = HistoryEnv(UnconfinedTestDispatcher(testScheduler), startAt, cap)
    try {
        env.block()
    } finally {
        env.close()
    }
}

/** Runs [block] once against a fresh [HistoryEnv] whose database is closed, and once against one whose history table is gone. */
internal suspend fun TestScope.withBrokenDatabases(block: suspend HistoryEnv.(String) -> Unit) {
    for (how in listOf("closed", "dropped")) {
        withHistory {
            if (how == "closed") sqlite.close() else sqlite.execute(null, "DROP TABLE readingHistoryEntity", 0)
            block(how)
        }
    }
}

internal fun session(
    series: SeriesRef,
    chapterId: String,
    number: Double? = null,
    progress: Double = 0.5,
    rating: ContentRating? = null,
    label: String = "Chapter $chapterId",
    alwaysIncognito: Boolean = false,
    novel: Boolean = false,
): ReadingSession =
    ReadingSession(
        series = series,
        chapterId = chapterId,
        sourceLabel = "Source ${series.sourceId}",
        title = "Title ${series.mangaId}",
        chapterLabel = label,
        chapterIndex = chapterId.filter(Char::isDigit).toIntOrNull() ?: 0,
        chapterNumber = number,
        progressFraction = progress,
        isNovel = novel,
        coverUrl = "https://example.org/${series.mangaId}.png",
        sourceAlwaysIncognito = alwaysIncognito,
        contentRating = rating,
    )

/** A record as a reader would have left it, for tests that hand a removal back. */
internal fun record(
    series: SeriesRef,
    chapterId: String,
    at: Long,
    ms: Long = 0L,
    number: Double? = null,
    rating: ContentRating? = null,
    updatedAt: Long = at,
): HistoryRecord =
    HistoryRecord(
        series = series,
        chapterId = chapterId,
        sourceLabel = "Source",
        title = "Title ${series.mangaId}",
        chapterLabel = "Chapter $chapterId",
        chapterIndex = 0,
        chapterNumber = number,
        progressFraction = 0.5,
        timeReadMs = ms,
        isNovel = false,
        timestampEpochMillis = at,
        updatedAtEpochMillis = updatedAt,
        coverUrl = null,
        contentRating = rating,
    )

internal fun <T> Outcome<T>.value(): T = assertIs<Outcome.Success<T>>(this).value

internal fun Outcome<*>.error(): AppError = assertIs<Outcome.Failure>(this).error

/** Skips the emissions that are not yet the one a test waits for: a write may reach a watcher as one or as two emissions. */
internal suspend fun <T> ReceiveTurbine<T>.awaitMatching(accept: (T) -> Boolean): T {
    while (true) {
        val item = awaitItem()
        if (accept(item)) return item
    }
}

internal fun HistoryRemoval.chapters(): List<String> = records.map { it.chapterId }

internal fun assertNothingRemoved(removal: HistoryRemoval) {
    assertEquals(emptyList(), removal.records)
    assertEquals(0L, removal.bankedTimeMs)
    assertEquals(0L, removal.zeroedBankMs)
    assertEquals(true, removal.isEmpty)
}

/** A driver that remembers the queries that ran through it, so a test can explain exactly the statement that was sent. */
internal class RecordingDriver(
    private val delegate: SqlDriver,
) : SqlDriver by delegate {
    private class Recorded(
        val sql: String,
        val parameters: Int,
        val binders: (SqlPreparedStatement.() -> Unit)?,
    )

    private val queries = mutableListOf<Recorded>()

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> {
        queries += Recorded(sql, parameters, binders)
        return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
    }

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> {
        queries += Recorded(sql, parameters, binders)
        return delegate.execute(identifier, sql, parameters, binders)
    }

    /** `EXPLAIN QUERY PLAN` of the most recent statement, one line per step, bound exactly as the generated code bound it. */
    fun planOfLastQuery(): String {
        val last = queries.last()
        val steps = mutableListOf<String>()
        delegate.executeQuery(
            null,
            "EXPLAIN QUERY PLAN ${last.sql}",
            { cursor ->
                while (cursor.next().value) steps += cursor.getString(3).orEmpty()
                QueryResult.Unit
            },
            last.parameters,
            last.binders,
        )
        return steps.joinToString("\n")
    }
}
