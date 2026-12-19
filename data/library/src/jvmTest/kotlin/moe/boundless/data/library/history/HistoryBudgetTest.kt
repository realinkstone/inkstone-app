package moe.boundless.data.library.history

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.data.testing.scaledBudget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * The budgets of design 5.3 on a full table: 3000 history rows over 1000 saved titles with 10,000 read marks, so a write has the
 * refresh of the maintained columns to pay for too. Reading the whole history takes 15 ms, one record 5 ms, and clearing
 * everything 100 ms. The JVM figures stand for a mid-range phone, and [scaledBudget] stretches them for a Kotlin/Native binary.
 */
class HistoryBudgetTest {
    private fun p95(samples: List<Duration>): Duration = samples.sorted()[(samples.size * 95 / 100).coerceAtMost(samples.size - 1)]

    private fun median(samples: List<Duration>): Duration = samples.sorted()[samples.size / 2]

    private suspend fun samples(
        runs: Int,
        block: suspend (Int) -> Unit,
    ): List<Duration> {
        repeat(5) { block(-1 - it) }
        return (0 until runs).map {
            val start = TimeSource.Monotonic.markNow()
            block(it)
            start.elapsedNow()
        }
    }

    private fun fullTable(): HistoryEnv {
        val env = HistoryEnv(Dispatchers.Default, startAt = 100_000_000_100L)
        env.seedRows(3000, ms = 60_000L, titles = 1000)
        env.sqlite.execute(
            null,
            """
            WITH RECURSIVE n(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < 999)
            INSERT INTO libraryEntryEntity (
                sourceId, mangaId, sourceLabel, title, titleKey, addedAtEpochMillis, updatedAtEpochMillis, knownChapterCount, unreadCount
            )
            SELECT 'src', 'm' || i, 'Source', 'Title ' || i, 'title ' || i, i, i, 30, 30 FROM n
            """.trimIndent(),
            0,
        )
        env.sqlite.execute(
            null,
            """
            WITH RECURSIVE n(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < 9999)
            INSERT INTO readChapterEntity (sourceId, mangaId, chapterId, readAtEpochMillis)
            SELECT 'src', 'm' || (i % 1000), 'r' || i, 0 FROM n
            """.trimIndent(),
            0,
        )
        return env
    }

    @Test
    fun `reading the whole history of a full table fits its budget`() =
        runTest {
            val env = fullTable()
            try {
                assertEquals(
                    3000,
                    env.history.records
                        .first()
                        .size,
                )
                val took = p95(samples(40) { env.history.records.first() })

                assertTrue(took <= scaledBudget(15.milliseconds), "took $took")
            } finally {
                env.close()
            }
        }

    @Test
    fun `recording a place in a full table fits its budget`() =
        runTest {
            val env = fullTable()
            try {
                val series = SeriesRef("src", "m5")
                val took =
                    p95(
                        samples(100) {
                            env.history.record(session(series, "c5", progress = 0.5 + it * 0.0001, number = 5.0)).value()
                        },
                    )

                assertEquals(3000L, env.rowCount())
                assertTrue(took <= scaledBudget(5.milliseconds), "took $took")
            } finally {
                env.close()
            }
        }

    @Test
    fun `recording a new chapter in a full table trims the oldest and fits its budget`() =
        runTest {
            val env = fullTable()
            try {
                val took =
                    p95(
                        samples(100) {
                            env.clock.advanceTo(100_000_001_000L + (it + 10) * 1_000L)
                            env.history.record(session(SeriesRef("src", "m${(it + 10) % 1000}"), "new$it")).value()
                        },
                    )

                assertEquals(3000L, env.rowCount())
                assertTrue(took <= scaledBudget(5.milliseconds), "took $took")
            } finally {
                env.close()
            }
        }

    @Test
    fun `clearing everything from a full table fits its budget`() =
        runTest {
            val runs = mutableListOf<Duration>()
            repeat(9) {
                val env = fullTable()
                try {
                    val start = TimeSource.Monotonic.markNow()
                    val removal = env.history.clear(HistoryClearRange.Everything, 0L, 0L).value()
                    runs += start.elapsedNow()
                    assertEquals(3000, removal.records.size)
                    assertEquals(0L, env.rowCount())
                } finally {
                    env.close()
                }
            }
            // One call a clear, so the median is its cost; the first runs warm the JIT up.
            val took = median(runs)

            assertTrue(took <= scaledBudget(100.milliseconds), "took $took")
        }

    @Test
    fun `removing a title from a full table is a small write`() =
        runTest {
            val env = fullTable()
            try {
                val took = median(samples(30) { env.history.removeTitle(SeriesRef("src", "m${it + 100}")).value() })

                assertTrue(took <= scaledBudget(5.milliseconds), "took $took")
            } finally {
                env.close()
            }
        }
}
