package moe.boundless.data.library.history

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryRemoval
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Undo: what a removal took out comes back, a chapter read again since keeps its new row, and no reading time is counted twice. */
class HistoryRestoreTest {
    private val a = SeriesRef("src", "a")
    private val b = SeriesRef("src", "b")
    private val now = 1_000_000_000_000L
    private val hour = 3_600_000L

    @Test
    fun `restoring puts the removed rows back in order with their time`() =
        runTest {
            withHistory {
                open(a, "old", at = now - 3 * hour)
                open(b, "recent", at = now)
                read(a, "old", 1_000L)
                read(b, "recent", 2_000L)
                val removal = history.clear(HistoryClearRange.Last2Hours, now, now - 10 * hour).value()
                assertEquals(listOf("old"), chapterIds())

                val back = history.restore(removal).value()

                assertEquals(1, back)
                assertEquals(listOf("recent", "old"), chapterIds())
                assertEquals(2_000L, row(b, "recent")!!.timeReadMs)
                assertEquals(0L, bank())
                assertEquals(3_000L, total())
            }
        }

    @Test
    fun `restoring a title does not count its time twice`() =
        runTest {
            withHistory {
                open(a, "c1", at = now)
                read(a, "c1", 4_000L)
                val removal = history.removeTitle(a).value()

                history.restore(removal).value()

                assertEquals(4_000L, row(a, "c1")!!.timeReadMs)
                assertEquals(0L, bank())
                assertEquals(4_000L, total())
            }
        }

    @Test
    fun `a chapter read again since keeps its new row and the old time stays banked`() =
        runTest {
            withHistory {
                open(a, "c1", at = now)
                read(a, "c1", 4_000L)
                val removal = history.removeTitle(a).value()
                open(a, "c1", at = now + 60_000L)
                read(a, "c1", 100L)

                val back = history.restore(removal).value()

                assertEquals(0, back)
                assertEquals(1L, rowCount())
                assertEquals(100L, row(a, "c1")!!.timeReadMs)
                assertEquals(now + 60_000L, row(a, "c1")!!.timestampEpochMillis)
                assertEquals(4_000L, bank())
                assertEquals(4_100L, total())
            }
        }

    @Test
    fun `only the chapters that return take their time out of the bank`() =
        runTest {
            withHistory {
                open(a, "c1", at = now)
                open(a, "c2", at = now + 1)
                read(a, "c1", 4_000L)
                read(a, "c2", 6_000L)
                val removal = history.removeTitle(a).value()
                open(a, "c2", at = now + 60_000L)

                val back = history.restore(removal).value()

                assertEquals(1, back)
                assertEquals(listOf("c2", "c1"), chapterIds())
                assertEquals(4_000L, row(a, "c1")!!.timeReadMs)
                assertEquals(0L, row(a, "c2")!!.timeReadMs)
                assertEquals(6_000L, bank())
                assertEquals(10_000L, total())
            }
        }

    @Test
    fun `restored rows are stamped as touched now and keep the time they were read`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L)
                val removal = history.removeTitle(a).value()
                clock.advanceTo(9_000L)

                history.restore(removal).value()

                assertEquals(1_000L, row(a, "c1")!!.timestampEpochMillis)
                assertEquals(9_000L, row(a, "c1")!!.updatedAtEpochMillis)
            }
        }

    @Test
    fun `restoring puts the rating back`() =
        runTest {
            withHistory {
                open(a, "m", rating = ContentRating.Mature, at = 1_000L)
                open(a, "r", rating = ContentRating.Restricted, at = 2_000L)
                open(a, "u", rating = ContentRating.Unknown, at = 3_000L)
                open(a, "n", rating = null, at = 4_000L)
                val before = history.records.first().associate { it.chapterId to it.contentRating }

                history.restore(history.removeTitle(a).value()).value()

                assertEquals(before, history.records.first().associate { it.chapterId to it.contentRating })
                assertEquals("restricted", row(a, "r")!!.contentRating)
                assertNull(row(a, "n")!!.contentRating)
            }
        }

    @Test
    fun `restoring every field of a row gives the row back as it was`() =
        runTest {
            withHistory {
                open(a, "c1", number = 4.5, at = 1_000L, progress = 0.4, rating = ContentRating.Mature, label = "Four and a half")
                read(a, "c1", 3_000L)
                val before = history.recordsFor(a).single()
                val removal = history.removeTitle(a).value()
                clock.advanceTo(7_000L)

                history.restore(removal).value()

                assertEquals(before.copy(updatedAtEpochMillis = 7_000L), history.recordsFor(a).single())
            }
        }

    @Test
    fun `clearing everything and undoing gives back the trimmed time it zeroed`() =
        runTest {
            withHistory(cap = 4) {
                for (i in 1..6) {
                    open(a, "c$i", at = now + i)
                    read(a, "c$i", 1_000L)
                }
                assertEquals(4L, rowCount())
                assertEquals(6_000L, total())

                val removal = history.clear(HistoryClearRange.Everything, now, now).value()
                assertEquals(0L, total())
                history.restore(removal).value()

                assertEquals(4L, rowCount())
                assertEquals(2_000L, bank())
                assertEquals(6_000L, total())
            }
        }

    @Test
    fun `undoing a clear of only banked time gives the bank back`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L)
                read(a, "c1", 5_000L)
                history.removeTitle(a).value()
                val removal = history.clear(HistoryClearRange.Everything, now, now).value()
                assertEquals(0L, total())

                assertEquals(0, history.restore(removal).value())

                assertEquals(5_000L, bank())
                assertEquals(5_000L, total())
            }
        }

    @Test
    fun `restoring an empty removal does nothing`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L)
                val before = snapshot()
                val heard = watch()

                assertEquals(0, history.restore(HistoryRemoval(emptyList(), 0L)).value())

                assertEquals(before, snapshot())
                assertEquals(0, heard())
            }
        }

    @Test
    fun `restoring the same removal twice adds nothing the second time`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L)
                read(a, "c1", 2_000L)
                val removal = history.removeTitle(a).value()

                assertEquals(1, history.restore(removal).value())
                assertEquals(0, history.restore(removal).value())

                assertEquals(1L, rowCount())
                assertEquals(0L, bank())
                assertEquals(2_000L, total())
            }
        }

    @Test
    fun `the bank never goes below zero`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L)
                read(a, "c1", 5_000L)
                val removal = history.removeTitle(a).value()
                history.clear(HistoryClearRange.Everything, now, now).value()
                assertEquals(0L, bank())

                history.restore(removal).value()

                assertEquals(0L, bank())
                assertEquals(5_000L, rowTime())
            }
        }

    @Test
    fun `a row that is listed twice in a removal comes back once`() =
        runTest {
            withHistory {
                val twice = record(a, "c1", at = 1_000L, ms = 700L)

                val back = history.restore(HistoryRemoval(listOf(twice, twice), bankedTimeMs = 1_400L)).value()

                assertEquals(1, back)
                assertEquals(1L, rowCount())
            }
        }

    @Test
    fun `restoring into a full table trims it back to the cap`() =
        runTest {
            withHistory(cap = 3) {
                open(a, "old", at = 1_000L)
                read(a, "old", 800L)
                val removal = history.removeTitle(a).value()
                for (i in 1..3) open(b, "n$i", at = 10_000L + i)

                history.restore(removal).value()

                assertEquals(3L, rowCount())
                assertEquals(listOf("n3", "n2", "n1"), chapterIds())
                assertEquals(800L, bank())
                assertEquals(800L, total())
            }
        }
}
