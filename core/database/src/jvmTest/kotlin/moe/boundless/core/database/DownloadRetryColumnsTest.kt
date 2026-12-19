package moe.boundless.core.database

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Migration 16 gives a download the three columns its automatic retries keep, on a new install and on an upgrade. */
class DownloadRetryColumnsTest {
    private class Retry(
        val failureKind: String?,
        val attemptCount: Long,
        val nextRetryAtEpochMillis: Long?,
    )

    private fun BoundlessDatabase.retryOf(chapterId: String): Retry =
        downloadEntityQueries
            .selectOne("ext", "m1", chapterId) { _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, _, kind, attempts, nextAt ->
                Retry(kind, attempts, nextAt)
            }.executeAsOne()

    private fun BoundlessDatabase.insert(chapterId: String) {
        downloadEntityQueries.insertRecord(
            sourceId = "ext",
            mangaId = "m1",
            chapterId = chapterId,
            mangaTitle = "T",
            chapterLabel = "Chapter $chapterId",
            coverUrl = null,
            triggerKind = "manual",
            status = "queued",
            pageCount = null,
            downloadedPageCount = 0L,
            byteSize = 0L,
            errorMessage = null,
            queuedAtEpochMillis = 1L,
            completedAtEpochMillis = null,
            scrambled = 0L,
            queuePosition = 1L,
        )
    }

    @Test
    fun `a new row has no failure kind no attempts and no due time`() {
        val database = BoundlessDatabase(createInMemoryDriver())
        database.insert("c1")

        val retry = database.retryOf("c1")

        assertNull(retry.failureKind)
        assertEquals(0L, retry.attemptCount)
        assertNull(retry.nextRetryAtEpochMillis)
    }

    @Test
    fun `an upgrade keeps a failed row from before and reads it as a plain failure`() {
        val old = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BoundlessDatabase.Schema.migrate(old, 1, 16)
        old.run(
            "INSERT INTO downloadEntity (sourceId, mangaId, chapterId, mangaTitle, chapterLabel, triggerKind, status, errorMessage, " +
                "queuedAtEpochMillis) VALUES ('ext', 'm1', 'old', 'T', 'Old', 'manual', 'failed', 'HTTP 503', 7)",
        )

        BoundlessDatabase.Schema.migrate(old, 16, BoundlessDatabase.Schema.version)

        val database = BoundlessDatabase(old)
        val retry = database.retryOf("old")
        assertNull(retry.failureKind)
        assertEquals(0L, retry.attemptCount)
        assertNull(retry.nextRetryAtEpochMillis)
        val row = database.downloadEntityQueries.selectOne("ext", "m1", "old").executeAsOne()
        assertEquals("failed", row.status)
        assertEquals("HTTP 503", row.errorMessage)
    }

    @Test
    fun `an upgrade ends with exactly the schema of a new install`() {
        val old = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        BoundlessDatabase.Schema.migrate(old, 1, 16)
        BoundlessDatabase.Schema.migrate(old, 16, BoundlessDatabase.Schema.version)

        val upgraded = old.column("SELECT name FROM pragma_table_info('downloadEntity') ORDER BY cid")
        val fresh = createInMemoryDriver().column("SELECT name FROM pragma_table_info('downloadEntity') ORDER BY cid")

        assertEquals(fresh, upgraded)
        assertEquals(listOf("failureKind", "attemptCount", "nextRetryAtEpochMillis"), upgraded.takeLast(3))
    }

    @Test
    fun `a failure writes its kind its retry and its due time and a finish clears them`() {
        val database = BoundlessDatabase(createInMemoryDriver())
        database.insert("c1")

        database.downloadEntityQueries.markFailed(40L, "HTTP 503", "network", 2L, 9_000L, "ext", "m1", "c1")
        val failed = database.retryOf("c1")
        assertEquals("network", failed.failureKind)
        assertEquals(2L, failed.attemptCount)
        assertEquals(9_000L, failed.nextRetryAtEpochMillis)

        database.downloadEntityQueries.markCompleted(40L, 10_000L, "ext", "m1", "c1")
        val done = database.retryOf("c1")
        assertNull(done.failureKind)
        assertEquals(0L, done.attemptCount)
        assertNull(done.nextRetryAtEpochMillis)
    }

    @Test
    fun `a retry that came due keeps its count and a tap on Retry starts the count over`() {
        val database = BoundlessDatabase(createInMemoryDriver())
        val queries = database.downloadEntityQueries
        database.insert("c1")
        queries.markFailed(0L, "x", "network", 2L, 9_000L, "ext", "m1", "c1")

        queries.requeueForRetry(5L, "ext", "m1", "c1")
        val due = database.retryOf("c1")
        assertEquals("network", due.failureKind)
        assertEquals(2L, due.attemptCount)
        assertNull(due.nextRetryAtEpochMillis)
        assertEquals("queued", queries.selectOne("ext", "m1", "c1").executeAsOne().status)

        queries.markFailed(0L, "x", "network", 3L, 12_000L, "ext", "m1", "c1")
        queries.requeueFailed(6L, "ext", "m1", "c1")
        val tapped = database.retryOf("c1")
        assertNull(tapped.failureKind)
        assertEquals(0L, tapped.attemptCount)
        assertNull(tapped.nextRetryAtEpochMillis)
    }

    @Test
    fun `forgetting a retry touches only a failed row`() {
        val database = BoundlessDatabase(createInMemoryDriver())
        val queries = database.downloadEntityQueries
        database.insert("failed")
        database.insert("queued")
        queries.markFailed(0L, "x", "network", 2L, 9_000L, "ext", "m1", "failed")
        queries.markFailed(0L, "x", "network", 2L, 9_000L, "ext", "m1", "queued")
        queries.requeueForRetry(7L, "ext", "m1", "queued")

        queries.forgetRetry("ext", "m1", "failed")
        queries.forgetRetry("ext", "m1", "queued")

        val forgotten = database.retryOf("failed")
        assertNull(forgotten.failureKind)
        assertEquals(0L, forgotten.attemptCount)
        assertNull(forgotten.nextRetryAtEpochMillis)
        assertEquals("failed", queries.selectOne("ext", "m1", "failed").executeAsOne().status)
        assertEquals(2L, database.retryOf("queued").attemptCount)
    }
}
