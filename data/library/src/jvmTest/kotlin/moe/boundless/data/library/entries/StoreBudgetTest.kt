package moe.boundless.data.library.entries

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.FixedClock
import moe.boundless.data.library.LibraryDb
import moe.boundless.data.testing.scaledBudget
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * The budgets of design 7.5 at the size ADR 0008 names, 10,000 saved titles: every update candidate with its shelves in 50 ms,
 * and the saved keys (the scan and the set) in 15 ms. The JVM figures stand for a mid-range phone, and [scaledBudget] stretches
 * them for a Kotlin/Native binary.
 */
class StoreBudgetTest {
    private val db = LibraryDb()
    private val dispatchers =
        object : DispatcherProvider {
            override val io = Dispatchers.Default
            override val default = Dispatchers.Default
            override val main = Dispatchers.Default
        }
    private val library = SqlLibraryRepository(db.database, dispatchers, InMemoryErrorLog(), FixedClock())

    @AfterTest
    fun close() = db.close()

    private fun p95(samples: List<Duration>): Duration = samples.sorted()[(samples.size * 95 / 100).coerceAtMost(samples.size - 1)]

    private fun median(samples: List<Duration>): Duration = samples.sorted()[samples.size / 2]

    private suspend fun samples(
        runs: Int,
        block: suspend () -> Unit,
    ): List<Duration> {
        repeat(5) { block() }
        return (0 until runs).map {
            val start = TimeSource.Monotonic.markNow()
            block()
            start.elapsedNow()
        }
    }

    /** Ten thousand titles scattered over eight sources, twenty shelves with two shelves for each title, and an estimate for a third. */
    private fun seed() {
        val titles = "WITH RECURSIVE n(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < 9999)"
        db.driver.execute(
            null,
            """
            $titles
            INSERT INTO libraryEntryEntity (
                sourceId, mangaId, sourceLabel, title, titleKey, addedAtEpochMillis, updatedAtEpochMillis, knownChapterCount,
                readCount, unreadCount, lastReadAtEpochMillis, lastCheckedAtEpochMillis, status, contentRating
            )
            SELECT 'src' || (i % 8), 'm' || i, 'Source', 'Title ' || i, 'title ' || i, i, i, (i * 31) % 700, (i * 13) % 300,
                   (i * 17) % 400, (i * 29) % 700, (i * 7919) % 100003,
                   CASE WHEN i % 4 = 0 THEN 'Ongoing' ELSE 'Completed' END, CASE WHEN i % 10 = 0 THEN 'mature' END
            FROM n
            """.trimIndent(),
            0,
        )
        db.driver.execute(
            null,
            """
            WITH RECURSIVE k(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM k WHERE i < 19)
            INSERT INTO libraryCategoryEntity (id, name, nameKey, sortOrder, updatedAtEpochMillis)
            SELECT 'cat' || i, 'Shelf ' || i, 'shelf ' || i, i, 1 FROM k
            """.trimIndent(),
            0,
        )
        for (rule in listOf("i % 20", "(i * 7 + 3) % 20")) {
            db.driver.execute(
                null,
                """
                $titles
                INSERT OR IGNORE INTO libraryEntryCategoryEntity (categoryId, sourceId, mangaId)
                SELECT 'cat' || ($rule), 'src' || (i % 8), 'm' || i FROM n
                """.trimIndent(),
                0,
            )
        }
        db.driver.execute(
            null,
            """
            $titles
            INSERT INTO releaseEstimateEntity (sourceId, mangaId, intervalMs, nextExpectedAtEpochMillis, sampleSize, confidence)
            SELECT 'src' || (i % 8), 'm' || i, 86400000, i * 1000, 5, 'Medium' FROM n WHERE i % 3 = 0
            """.trimIndent(),
            0,
        )
    }

    @Test
    fun `all update candidates of ten thousand titles with their shelves fit their budget`() =
        runTest {
            seed()

            val candidates = library.updateCandidates().value()
            // One call a check, so the median is its cost; a garbage collection pause in one run is not the query.
            val took = median(samples(20) { library.updateCandidates().value() })

            assertEquals(10_000, candidates.size)
            assertEquals(20_000, candidates.sumOf { it.categoryIds.size })
            assertEquals(3_334, candidates.count { it.nextExpectedAtEpochMillis != null })
            assertTrue(took <= scaledBudget(50.milliseconds), "took $took")
        }

    @Test
    fun `the saved keys of ten thousand titles fit their budget with the scan and the set`() =
        runTest {
            seed()

            val keys = library.observeSavedKeys().first()
            val took = p95(samples(40) { library.observeSavedKeys().first() })

            assertEquals(10_000, keys.size)
            assertTrue(took <= scaledBudget(15.milliseconds), "took $took")
        }
}
