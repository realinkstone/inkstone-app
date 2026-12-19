package moe.boundless.data.library

import app.cash.turbine.test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.sql.SqlReadMarks
import moe.boundless.data.testing.scaledBudget
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * The budget of design section 8: a library of 10,000 titles whose readers can have 500 chapters each, so up to 5,000,000
 * read marks, must cost memory and time proportional to **one series**, never to the library.
 *
 * | What | Budget on a mid-range phone, release build |
 * | --- | --- |
 * | Mark one chapter read, in a table of millions of marks | 5 ms |
 * | Read the marks of one series of 500 chapters | 20 ms |
 * | Mark all 500 chapters of a series read | 100 ms |
 * | Mark 100 series of 500 chapters unread, one transaction | 1.5 s |
 * | Marks held in memory for a series | at most its chapters, 500 ids |
 *
 * The test holds the data layer to them on the JVM, at the same figures (a JVM in memory database is about as fast as a phone
 * is slow, and [scaledBudget] stretches them for a Kotlin/Native binary). It seeds 10,000 saved titles and 500,000 marks
 * (1,000 titles read to the end) with SQL, and then checks that the cost of one operation does not grow with the table.
 */
class ReadMarksBudgetTest {
    private val db = LibraryDb()
    private val clock = FixedClock(5_000L)
    private val dispatchers =
        object : DispatcherProvider {
            override val io = Dispatchers.Default
            override val default = Dispatchers.Default
            override val main = Dispatchers.Default
        }
    private val marks: ReadMarks = SqlReadMarks(db.database, dispatchers, clock)

    @AfterTest
    fun close() = db.close()

    private fun seed(readTitles: Int) {
        db.driver.execute(
            null,
            """
            WITH RECURSIVE n(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < 9999)
            INSERT INTO libraryEntryEntity (sourceId, mangaId, sourceLabel, title, titleKey, addedAtEpochMillis, updatedAtEpochMillis, knownChapterCount, unreadCount)
            SELECT 'src', 'm' || i, 'src', 'Title ' || i, 'title ' || i, 1, 1, 500, 500 FROM n
            """.trimIndent(),
            0,
        )
        db.driver.execute(
            null,
            """
            WITH RECURSIVE t(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM t WHERE i < ${readTitles - 1}),
                           c(k) AS (SELECT 0 UNION ALL SELECT k + 1 FROM c WHERE k < 499)
            INSERT INTO readChapterEntity (sourceId, mangaId, chapterId, readAtEpochMillis)
            SELECT 'src', 'm' || t.i, 'c' || c.k, 1 FROM t, c
            """.trimIndent(),
            0,
        )
    }

    private fun title(index: Int) = SeriesRef("src", "m$index")

    private fun p95(samples: List<Duration>): Duration = samples.sorted()[(samples.size * 95 / 100).coerceAtMost(samples.size - 1)]

    private suspend fun timeEach(
        runs: Int,
        block: suspend (Int) -> Unit,
    ): List<Duration> =
        (0 until runs).map { run ->
            val start = TimeSource.Monotonic.markNow()
            block(run)
            start.elapsedNow()
        }

    @Test
    fun `marking one chapter read in a table of half a million marks fits its budget`() =
        runTest {
            seed(readTitles = 1_000)

            // Titles 1000 and up have no marks; marking one chapter inserts a row and refreshes one title's counts.
            val samples = timeEach(60) { run -> marks.markRead(title(5_000 + run), listOf("c1")) }

            assertTrue(p95(samples) <= scaledBudget(5.milliseconds), "p95 was ${p95(samples)}")
        }

    @Test
    fun `reading the marks of a series of five hundred chapters fits its budget and holds only that series`() =
        runTest {
            seed(readTitles = 1_000)

            val start = TimeSource.Monotonic.markNow()
            val state = marks.observe(title(7)).first()
            val took = start.elapsedNow()

            assertEquals(500, state.readChapterIds.size)
            assertTrue(took <= scaledBudget(20.milliseconds), "took $took")
        }

    @Test
    fun `marking all five hundred chapters of a series read fits its budget`() =
        runTest {
            seed(readTitles = 1_000)
            val ids = (0 until 500).map { "c$it" }

            val samples = timeEach(5) { run -> marks.markRead(title(6_000 + run), ids) }

            assertTrue(p95(samples) <= scaledBudget(100.milliseconds), "p95 was ${p95(samples)}")
            assertEquals(
                500L,
                db.database.libraryEntryEntityQueries
                    .selectByKey("src", "m6000")
                    .executeAsOne()
                    .readCount,
            )
        }

    @Test
    fun `marking a hundred series of five hundred chapters unread fits its budget in one transaction`() =
        runTest {
            seed(readTitles = 1_000)
            val hundred = (0 until 100).map(::title)

            val start = TimeSource.Monotonic.markNow()
            marks.markAllUnread(hundred)
            val took = start.elapsedNow()

            assertTrue(took <= scaledBudget(1_500.milliseconds), "took $took")
            marks.observe(title(3)).test {
                assertTrue(awaitItem().readChapterIds.isEmpty())
                cancelAndIgnoreRemainingEvents()
            }
            marks.observe(title(150)).test {
                assertEquals(500, awaitItem().readChapterIds.size)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the cost of one mark does not grow with the number of marks in the table`() =
        runTest {
            seed(readTitles = 20)
            val small = timeEach(80) { run -> marks.markRead(title(5_000 + run), listOf("c1")) }
            seed100k()
            val large = timeEach(80) { run -> marks.markRead(title(7_000 + run), listOf("c1")) }

            val median = { list: List<Duration> -> list.sorted()[list.size / 2] }
            // A scan of the table would make the second run 50 times slower. Noise gets generous room.
            assertTrue(median(large) <= median(small) * 8 + 1.milliseconds, "small ${median(small)} large ${median(large)}")
        }

    private fun seed100k() {
        db.driver.execute(
            null,
            """
            WITH RECURSIVE t(i) AS (SELECT 100 UNION ALL SELECT i + 1 FROM t WHERE i < 999),
                           c(k) AS (SELECT 0 UNION ALL SELECT k + 1 FROM c WHERE k < 499)
            INSERT INTO readChapterEntity (sourceId, mangaId, chapterId, readAtEpochMillis)
            SELECT 'src', 'm' || t.i, 'c' || c.k, 1 FROM t, c
            """.trimIndent(),
            0,
        )
    }
}
