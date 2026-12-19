@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.data.library.updates

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.model.library.LibraryUpdateStatus
import moe.boundless.core.model.library.SourceSweepStat
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.LibraryDb
import moe.boundless.data.library.testDispatchers

/** A writer that refuses once [refusing] is set, so a test sees what the store does when the database says no. */
internal class RefusingDriver(
    private val delegate: SqlDriver,
) : SqlDriver by delegate {
    var refusing: Boolean = false

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> {
        if (refusing) throw IllegalStateException("disk is full")
        return delegate.execute(identifier, sql, parameters, binders)
    }
}

/** The status store over the production schema in memory, with an error log a test can read. */
internal class StatusEnv(
    scope: TestScope,
) {
    private val sqlite: SqlDriver = createInMemoryDriver()
    val driver = RefusingDriver(sqlite)
    val db = LibraryDb(driver)
    val log = InMemoryErrorLog()
    val store = SqlLibraryUpdateStatusStore(db.database, testDispatchers(UnconfinedTestDispatcher(scope.testScheduler)), log)

    /** Runs one statement straight on SQLite, to set up a row the store would not write. */
    fun sql(statement: String) {
        sqlite.execute(null, statement, 0)
    }

    fun close() = sqlite.close()
}

/** Runs [block] against a fresh [StatusEnv] on the scheduler of this test, and closes the database after it. */
internal suspend fun TestScope.withStatus(block: suspend StatusEnv.() -> Unit) {
    val env = StatusEnv(this)
    try {
        env.block()
    } finally {
        env.close()
    }
}

/** A status with every figure set, so a round trip shows each field arrives in its own place. */
internal fun fullStatus(
    at: Long = 1_790_000_000_000L,
    trigger: UpdateTrigger = UpdateTrigger.Manual,
): LibraryUpdateStatus =
    LibraryUpdateStatus(
        atEpochMillis = at,
        trigger = trigger,
        checked = 50,
        skipped = 203,
        updated = 4,
        failed = 1,
        skippedMissing = 1,
        skippedDisabled = 2,
        skippedUnreachable = 3,
        durationMs = 4_200L,
        sources =
            linkedMapOf(
                "a" to SourceSweepStat(checked = 40, failed = 0, elapsedMs = 1_800L, tripped = false),
                "b" to SourceSweepStat(checked = 10, failed = 1, elapsedMs = 21_000L, tripped = true),
            ),
    )
