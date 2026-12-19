@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.data.library.entries

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.Category
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.FixedClock
import moe.boundless.data.library.LibraryDb
import moe.boundless.data.library.sql.SqlReadMarks
import moe.boundless.data.library.testDispatchers
import kotlin.test.assertIs

/**
 * The real repositories over the production schema in memory, with one dispatcher for every thing they run on and an error
 * log a test can read. [FlakyDriver] sits between them and SQLite so a test can make the n-th write fail.
 */
internal class StoreEnv(
    dispatcher: CoroutineDispatcher,
    startAt: Long = 1_000L,
) {
    val sqlite: SqlDriver = createInMemoryDriver()
    val driver = FlakyDriver(sqlite)
    val db = LibraryDb(driver)
    val clock = FixedClock(startAt)
    val log = InMemoryErrorLog()
    val dispatchers = testDispatchers(dispatcher)
    private var shelfNumber = 0
    val library = SqlLibraryRepository(db.database, dispatchers, log, clock)
    val shelves = SqlCategoryRepository(db.database, dispatchers, log, clock, newId = { "shelf-${++shelfNumber}" })
    val marks = SqlReadMarks(db.database, dispatchers, clock)
    val linked = SqlLinkedSources(db.database, dispatchers, log)
    val merger = SqlDuplicateMerger(db.database, dispatchers, log, clock)

    val entryQueries get() = db.database.libraryEntryEntityQueries
    val memberQueries get() = db.database.libraryEntryCategoryEntityQueries
    val shelfQueries get() = db.database.libraryCategoryEntityQueries
    val estimateQueries get() = db.database.releaseEstimateEntityQueries

    /** The raw stored row of a saved title, for what the domain type hides. */
    fun row(series: SeriesRef) = entryQueries.selectByKey(series.sourceId, series.mangaId).executeAsOne()

    /** The one shelf of a test that made exactly one. */
    suspend fun onlyShelf(): Category =
        shelves.summaries
            .first()
            .single()
            .category

    /** Runs one statement straight on SQLite, to set up or break a state the repositories would not. */
    fun sql(statement: String) {
        sqlite.execute(null, statement, 0)
    }

    fun close() = sqlite.close()
}

/** Runs [block] against a fresh [StoreEnv] on the scheduler of this test, and closes the database after it. */
internal suspend fun TestScope.withEnv(
    startAt: Long = 1_000L,
    block: suspend StoreEnv.() -> Unit,
) {
    val env = StoreEnv(UnconfinedTestDispatcher(testScheduler), startAt)
    try {
        env.block()
    } finally {
        env.close()
    }
}

/** A writer that refuses once [failAfter] statements have run, so a bulk call fails at its second step. */
internal class FlakyDriver(
    private val delegate: SqlDriver,
) : SqlDriver by delegate {
    /** How many statements may still run; negative means all of them. */
    var failAfter: Int = -1

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> {
        if (failAfter == 0) throw IllegalStateException("disk is full")
        if (failAfter > 0) failAfter--
        return delegate.execute(identifier, sql, parameters, binders)
    }
}

internal fun <T> Outcome<T>.value(): T = assertIs<Outcome.Success<T>>(this).value

internal fun Outcome<*>.error(): AppError = assertIs<Outcome.Failure>(this).error
