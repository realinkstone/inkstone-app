package moe.boundless.data.library.history

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryRemoval
import moe.boundless.core.model.library.LibraryStats
import moe.boundless.data.library.ReadOrigin
import moe.boundless.data.library.sql.SeriesStats
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The maintained columns of a saved title (last read time and progress) follow every write, trim and removal, because each one
 * refreshes them in its own transaction. The random test compares them with a recomputation after every step.
 */
class HistoryStatsTest {
    private val a = SeriesRef("src", "a")
    private val b = SeriesRef("src", "b")

    @Test
    fun `recording moves the last read time and the progress of a saved title`() =
        runTest {
            withHistory {
                db.save(a, known = 10)

                open(a, "c1", at = 100L, progress = 0.5)
                assertEquals(100L, entry(a).lastReadAtEpochMillis)
                assertEquals(50L, entry(a).progressPermille)

                open(a, "c2", at = 200L, progress = 0.25)
                assertEquals(200L, entry(a).lastReadAtEpochMillis)
                assertEquals(25L, entry(a).progressPermille)
            }
        }

    @Test
    fun `a rewrite of the chapter moves the progress and the time`() =
        runTest {
            withHistory {
                db.save(a, known = 10)
                open(a, "c1", at = 100L, progress = 0.2)

                open(a, "c1", at = 900L, progress = 0.9)

                assertEquals(900L, entry(a).lastReadAtEpochMillis)
                assertEquals(90L, entry(a).progressPermille)
            }
        }

    @Test
    fun `a finished chapter adds no share of its own to the progress`() =
        runTest {
            withHistory {
                db.save(a, known = 10)
                marks.markRead(a, listOf("c1"), ReadOrigin.Manual).value()

                open(a, "c1", at = 100L, progress = 1.0)

                assertEquals(100L, entry(a).lastReadAtEpochMillis)
                assertEquals(100L, entry(a).progressPermille)
            }
        }

    @Test
    fun `a title with no known total has a time but no progress`() =
        runTest {
            withHistory {
                db.save(a, known = null)

                open(a, "c1", at = 100L, progress = 0.5)

                assertEquals(100L, entry(a).lastReadAtEpochMillis)
                assertNull(entry(a).progressPermille)
            }
        }

    @Test
    fun `reading time leaves them alone`() =
        runTest {
            withHistory {
                db.save(a, known = 10)
                open(a, "c1", at = 100L, progress = 0.5)
                clock.advanceTo(5_000L)

                read(a, "c1", 3_000L)

                assertEquals(100L, entry(a).lastReadAtEpochMillis)
                assertEquals(50L, entry(a).progressPermille)
            }
        }

    @Test
    fun `removing the newest row falls back to the row before it`() =
        runTest {
            withHistory {
                db.save(a, known = 10)
                open(a, "c1", at = 100L, progress = 0.4)
                open(a, "c2", at = 200L, progress = 0.8)

                history.remove(history.recordsFor(a).first()).value()

                assertEquals(100L, entry(a).lastReadAtEpochMillis)
                assertEquals(40L, entry(a).progressPermille)
            }
        }

    @Test
    fun `removing a title clears them`() =
        runTest {
            withHistory {
                db.save(a, known = 10)
                open(a, "c1", at = 100L, progress = 0.4)

                history.removeTitle(a).value()

                assertEquals(0L, entry(a).lastReadAtEpochMillis)
                assertEquals(0L, entry(a).progressPermille)
            }
        }

    @Test
    fun `clearing a range or everything refreshes the titles it touched`() =
        runTest {
            withHistory {
                db.save(a, known = 10)
                db.save(b, known = 10)
                open(a, "c1", at = 100L, progress = 0.4)
                open(b, "c1", at = 5_000L, progress = 0.6)

                history.clear(HistoryClearRange.Today, 6_000L, 4_000L).value()
                assertEquals(100L, entry(a).lastReadAtEpochMillis)
                assertEquals(0L, entry(b).lastReadAtEpochMillis)

                history.clear(HistoryClearRange.Everything, 6_000L, 4_000L).value()
                assertEquals(0L, entry(a).lastReadAtEpochMillis)
                assertEquals(0L, entry(a).progressPermille)
            }
        }

    @Test
    fun `clearing the titles that are not saved leaves a saved title as it is`() =
        runTest {
            withHistory {
                db.save(a, known = 10)
                open(a, "c1", at = 100L, progress = 0.4)
                open(b, "c1", at = 200L)

                history.clear(HistoryClearRange.NotInLibrary, 6_000L, 4_000L).value()

                assertEquals(100L, entry(a).lastReadAtEpochMillis)
                assertEquals(40L, entry(a).progressPermille)
            }
        }

    @Test
    fun `restoring brings them back`() =
        runTest {
            withHistory {
                db.save(a, known = 10)
                open(a, "c1", at = 100L, progress = 0.4)
                val removal = history.removeTitle(a).value()
                assertEquals(0L, entry(a).lastReadAtEpochMillis)

                history.restore(removal).value()

                assertEquals(100L, entry(a).lastReadAtEpochMillis)
                assertEquals(40L, entry(a).progressPermille)
            }
        }

    @Test
    fun `a title that is not saved gets no library entry from any write`() =
        runTest {
            withHistory {
                open(a, "c1", at = 100L)
                history.restore(history.removeTitle(a).value()).value()

                assertEquals(
                    0L,
                    db.database.libraryEntryEntityQueries
                        .countAll()
                        .executeAsOne(),
                )
            }
        }

    @Test
    fun `an incognito record changes no column`() =
        runTest {
            withHistory {
                db.save(a, known = 10)
                open(a, "c1", at = 100L, progress = 0.4)
                incognito.set(true)

                history.record(session(a, "c2", progress = 0.9))

                assertEquals(100L, entry(a).lastReadAtEpochMillis)
                assertEquals(40L, entry(a).progressPermille)
            }
        }

    @Test
    fun `maintained columns equal their recomputation after any sequence of writes`() =
        runTest {
            for (seed in 1..25) {
                withHistory(startAt = 1_000L, cap = 5) {
                    Walk(this, Random(seed)).run(steps = 120)
                }
            }
        }

    /** One random run: history writes, removals, undo, read marks and saving, with a small cap so trims are common. */
    private class Walk(
        private val env: HistoryEnv,
        private val random: Random,
    ) {
        private val pool = (0 until 4).map { SeriesRef("src", "t$it") }
        private val known = mapOf(pool[0] to 8, pool[1] to null, pool[2] to 6, pool[3] to 12)
        private val chapters = (0 until 6).map { "c$it" }
        private val removals = mutableListOf<HistoryRemoval>()
        private var time = 1_000L
        private var credited = 0L

        suspend fun run(steps: Int) {
            save(pool[0])
            save(pool[1])
            repeat(steps) { step ->
                val label = "step $step"
                randomWrite()
                assertColumns(label)
                assertEquals(credited, env.total(), "$label total")
                assertTrue(env.log.entries.isEmpty(), "$label logged ${env.log.entries}")
            }
        }

        private suspend fun randomWrite() {
            val series = pool.random(random)
            val chapter = chapters.random(random)
            when (random.nextInt(10)) {
                0, 1, 2 -> {
                    // Few distinct times, so the tie break between equal times is exercised.
                    time += random.nextLong(0, 3) * 100L
                    val progress = listOf(0.0, 0.3, 1.0).random(random)
                    env.open(series, chapter, number = chapters.indexOf(chapter).toDouble(), at = time, progress = progress)
                }

                3 -> {
                    val delta = random.nextLong(1, 500)
                    env.read(series, chapter, delta)?.let { credited += delta }
                }

                4 -> {
                    env.history.records
                        .first()
                        .randomOrNull(random)
                        ?.let { removals += env.history.remove(it).value() }
                }

                5 -> {
                    removals += env.history.removeTitle(series).value()
                }

                6 -> {
                    val range = listOf(HistoryClearRange.Last2Hours, HistoryClearRange.Today, HistoryClearRange.NotInLibrary).random(random)
                    removals += env.history.clear(range, time + 100L, time - 200L).value()
                }

                7 -> {
                    removals.randomOrNull(random)?.let { env.history.restore(it).value() }
                }

                8 -> {
                    val ids = chapters.filter { random.nextInt(3) == 0 }
                    if (random.nextBoolean()) {
                        env.marks.markRead(series, ids, ReadOrigin.Manual).value()
                    } else {
                        env.marks.markUnread(series, ids).value()
                    }
                }

                else -> {
                    toggleSaved(pool[2])
                }
            }
        }

        private fun toggleSaved(series: SeriesRef) {
            val queries = env.db.database.libraryEntryEntityQueries
            if (queries.isSaved(series.sourceId, series.mangaId).executeAsOne() > 0L) {
                queries.deleteByKey(series.sourceId, series.mangaId)
            } else {
                save(series)
            }
        }

        // What the library repository does when it adds a title: the row, then the counts its marks and history give.
        private fun save(series: SeriesRef) {
            env.db.save(series, known[series])
            SeriesStats(env.db.database).refresh(series)
        }

        private suspend fun assertColumns(label: String) {
            for (series in pool) {
                val queries = env.db.database.libraryEntryEntityQueries
                val marks = env.db.database.readChapterEntityQueries
                if (queries.isSaved(series.sourceId, series.mangaId).executeAsOne() == 0L) continue
                val row = env.entry(series)
                val newest = env.history.recordsFor(series).firstOrNull()
                val readIds = marks.selectIdsForSeries(series.sourceId, series.mangaId).executeAsList().toSet()
                val open = newest?.takeIf { it.chapterId !in readIds }?.progressFraction
                val where = "$label ${series.mangaId}"
                assertEquals(readIds.size.toLong(), row.readCount, "$where read count")
                assertEquals(LibraryStats.unreadCount(known[series], readIds.size).toLong(), row.unreadCount, "$where unread")
                assertEquals(newest?.timestampEpochMillis ?: 0L, row.lastReadAtEpochMillis, "$where last read")
                val progress = LibraryStats.progressPermille(known[series], readIds.size, open)?.toLong()
                assertEquals(progress, row.progressPermille, "$where progress")
            }
        }
    }
}
