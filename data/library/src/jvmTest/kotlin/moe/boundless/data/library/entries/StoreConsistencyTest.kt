package moe.boundless.data.library.entries

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.core.model.library.LibraryStats
import moe.boundless.data.library.ReadOrigin
import moe.boundless.data.library.sql.SeriesStats
import moe.boundless.data.library.sql.toKnownTotal
import moe.boundless.data.testing.testNewEntry
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Design section 16: counts are maintained, never aggregated, so the code that writes their inputs must keep them right. A
 * seeded random sequence of read marks (the real `SqlReadMarks`), history rows (written the way the recorder will, with a
 * refresh in the same transaction), pins, adds, removes, update checks and viewed lists runs against the real repository, and after
 * every step each saved title's maintained columns must equal what a recomputation from its marks, its history and its total says.
 */
class StoreConsistencyTest {
    private val pool = (0 until 6).map { SeriesRef("ext", "t$it") }
    private val chapters = (0 until 15).map { "c$it" }

    @Test
    fun `maintained columns equal their recomputation after any sequence of writes`() =
        runTest {
            for (seed in 1..30) {
                withEnv(startAt = 5_000L) {
                    val random = Random(seed)
                    val totals = HashMap<SeriesRef, Int>()
                    repeat(150) { step ->
                        val label = "seed $seed step $step"
                        randomWrite(random, label)
                        assertMaintained(label)
                        assertTotalsOnlyRise(totals, label)
                    }
                }
            }
        }

    private suspend fun StoreEnv.randomWrite(
        random: Random,
        label: String,
    ) {
        val series = pool.random(random)
        when (random.nextInt(11)) {
            0 -> library.add(testNewEntry(series.mangaId, known = if (random.nextInt(4) == 0) null else random.nextInt(0, 25)))
            1 -> library.remove(pool.filter { random.nextInt(3) == 0 })
            2 -> marks.markRead(series, chapters.filter { random.nextInt(3) == 0 }, ReadOrigin.entries.random(random))
            3 -> marks.markUnread(series, chapters.filter { random.nextInt(3) == 0 })
            4 -> marks.markAllUnread(pool.filter { random.nextInt(4) == 0 })
            5 -> marks.prune(series, chapters.filter { random.nextInt(2) == 0 }.toSet())
            6 -> recordOpen(series, random)
            7 -> library.setPinned(pool.filter { random.nextBoolean() }, random.nextBoolean())
            8 -> library.applyObservations(observations(random), 7_000L)
            9 -> library.noteViewed(series, random.nextInt(0, 30))
            else -> removeHistoryRow(series, random)
        }
        assertTrue(log.entries.isEmpty(), "$label logged ${log.entries}")
    }

    /** The recorder's write: a history row and a refresh of the maintained columns, in one transaction. */
    private fun StoreEnv.recordOpen(
        series: SeriesRef,
        random: Random,
    ) {
        val chapter = random.nextInt(chapters.size)
        val progress = listOf(0.0, 0.1, 0.5, 0.97, 1.0).random(random)
        // Few distinct times, so the tie break between equal times is exercised.
        val at = 100L * random.nextInt(1, 6)
        db.database.transaction {
            db.opened(series, "c$chapter", number = chapter.toDouble(), at = at, progress = progress)
            SeriesStats(db.database).refresh(series)
        }
    }

    private fun StoreEnv.removeHistoryRow(
        series: SeriesRef,
        random: Random,
    ) {
        db.database.transaction {
            db.database.readingHistoryEntityQueries.deleteOne(series.sourceId, series.mangaId, "c${random.nextInt(chapters.size)}")
            SeriesStats(db.database).refresh(series)
        }
    }

    private fun observations(random: Random): List<ChapterObservation> =
        pool.filter { random.nextBoolean() }.map {
            ChapterObservation(it, if (random.nextInt(5) == 0) null else random.nextInt(0, 30), null, null)
        }

    /** Every saved title's columns against the recomputation from the read marks, the history rows and the stored total. */
    private fun StoreEnv.assertMaintained(label: String) {
        val saved = pool.filter { entryQueries.isSaved(it.sourceId, it.mangaId).executeAsOne() > 0L }
        for (series in saved) {
            val row = row(series)
            val read =
                db.database.readChapterEntityQueries
                    .selectIdsForSeries(series.sourceId, series.mangaId)
                    .executeAsList()
                    .toSet()
            val history =
                db.database.readingHistoryEntityQueries
                    .selectForSeries(series.sourceId, series.mangaId)
                    .executeAsList()
            val known = row.knownChapterCount.toKnownTotal()
            val newest = history.firstOrNull()
            val open = newest?.takeIf { it.chapterId !in read }?.progressFraction

            val where = "$label $series"
            assertEquals(read.size.toLong(), row.readCount, "readCount $where")
            assertEquals(LibraryStats.unreadCount(known, read.size).toLong(), row.unreadCount, "unreadCount $where")
            assertEquals(history.maxOfOrNull { it.timestampEpochMillis } ?: 0L, row.lastReadAtEpochMillis, "lastRead $where")
            assertEquals(LibraryStats.progressPermille(known, read.size, open)?.toLong(), row.progressPermille, "progress $where")
            assertTrue(row.newChapterCount >= 0L, "new count $where")
            assertEquals(5_000L, row.updatedAtEpochMillis, "update time $where")
        }
    }

    /** A total only moves up while a title stays saved; a title that was removed and saved again starts over. */
    private fun StoreEnv.assertTotalsOnlyRise(
        totals: MutableMap<SeriesRef, Int>,
        label: String,
    ) {
        for (series in pool) {
            if (entryQueries.isSaved(series.sourceId, series.mangaId).executeAsOne() == 0L) {
                totals.remove(series)
                continue
            }
            val known = row(series).knownChapterCount.toKnownTotal()
            val before = totals[series]
            if (before != null && known != null) assertTrue(known >= before, "$label $series went from $before to $known")
            if (known != null) totals[series] = known
        }
    }
}
