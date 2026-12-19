package moe.boundless.data.library.history

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryClearRange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Removing one row, a title or a range: the time moves into the bank, the removal is handed back newest first. */
class HistoryRemovalTest {
    private val a = SeriesRef("src", "a")
    private val b = SeriesRef("src", "b")
    private val now = 1_000_000_000_000L
    private val hour = 3_600_000L
    private val startOfToday = now - 15 * hour - hour / 2

    @Test
    fun `removing a chapter keeps its time in the total`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L)
                open(a, "c2", at = 2_000L)
                read(a, "c1", 5_000L)
                read(a, "c2", 7_000L)
                val before = total()

                val removal = history.remove(history.recordsFor(a).last()).value()

                assertEquals(listOf("c1"), removal.chapters())
                assertEquals(5_000L, removal.bankedTimeMs)
                assertEquals(0L, removal.zeroedBankMs)
                assertEquals(listOf("c2"), chapterIds())
                assertEquals(5_000L, bank())
                assertEquals(before, total())
            }
        }

    @Test
    fun `removing a chapter gives back the stored row and not a stale copy`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L, progress = 0.1)
                val stale = history.recordsFor(a).single()
                open(a, "c1", at = 2_000L, progress = 0.9)
                read(a, "c1", 3_000L)

                val removal = history.remove(stale).value()

                val gone = removal.records.single()
                assertEquals(0.9, gone.progressFraction)
                assertEquals(3_000L, gone.timeReadMs)
                assertEquals(2_000L, gone.timestampEpochMillis)
                assertEquals(3_000L, removal.bankedTimeMs)
            }
        }

    @Test
    fun `removing a chapter that is not there finds nothing`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L)

                assertNothingRemoved(history.remove(record(a, "gone", at = 5L, ms = 9L)).value())
                assertNothingRemoved(history.remove(record(b, "c1", at = 5L)).value())
                assertEquals(listOf("c1"), chapterIds())
                assertEquals(0L, bank())
            }
        }

    @Test
    fun `removing a title takes every chapter of it and nothing of another`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L)
                open(a, "c2", at = 3_000L)
                open(b, "c1", at = 2_000L)
                open(SeriesRef("other", "a"), "c1", at = 4_000L)
                read(a, "c1", 5_000L)
                read(a, "c2", 7_000L)

                val removal = history.removeTitle(a).value()

                assertEquals(listOf("c2", "c1"), removal.chapters())
                assertEquals(12_000L, removal.bankedTimeMs)
                assertEquals(listOf(SeriesRef("other", "a"), b), history.records.first().map { it.series })
                assertEquals(12_000L, bank())
            }
        }

    @Test
    fun `removing a title with no history finds nothing`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L)

                assertNothingRemoved(history.removeTitle(b).value())
                assertEquals(listOf("c1"), chapterIds())
            }
        }

    @Test
    fun `the last two hours and today use their own cutoffs`() =
        runTest {
            withHistory {
                open(a, "recent", at = now - 90 * 60_000L)
                open(a, "earlier", at = now - 5 * hour)
                open(a, "yesterday", at = now - 20 * hour)

                val two = history.clear(HistoryClearRange.Last2Hours, now, startOfToday).value()
                assertEquals(listOf("recent"), two.chapters())

                val today = history.clear(HistoryClearRange.Today, now, startOfToday).value()
                assertEquals(listOf("earlier"), today.chapters())
                assertEquals(listOf("yesterday"), chapterIds())
            }
        }

    @Test
    fun `a row read exactly at the cutoff goes and one a moment before stays`() =
        runTest {
            withHistory {
                open(a, "edge", at = now - 2 * hour)
                open(a, "before", at = now - 2 * hour - 1)

                val removal = history.clear(HistoryClearRange.Last2Hours, now, startOfToday).value()

                assertEquals(listOf("edge"), removal.chapters())
                assertEquals(listOf("before"), chapterIds())
            }
        }

    @Test
    fun `clearing a range banks the time of what it removes`() =
        runTest {
            withHistory {
                open(a, "old", at = now - 5 * hour)
                open(a, "new", at = now - 60_000L)
                read(a, "old", 1_000L)
                read(a, "new", 4_000L)

                val removal = history.clear(HistoryClearRange.Last2Hours, now, startOfToday).value()

                assertEquals(4_000L, removal.bankedTimeMs)
                assertEquals(4_000L, bank())
                assertEquals(5_000L, total())
            }
        }

    @Test
    fun `not in library removes the history of titles that are not saved and keeps a saved title`() =
        runTest {
            withHistory {
                db.save(a)
                open(a, "kept1", at = 1_000L)
                open(a, "kept2", at = 2_000L)
                open(b, "loose", at = 3_000L)
                open(SeriesRef("other", "a"), "same-id", at = 4_000L)
                read(b, "loose", 2_000L)

                val removal = history.clear(HistoryClearRange.NotInLibrary, now, startOfToday).value()

                assertEquals(listOf("same-id", "loose"), removal.chapters())
                assertEquals(2_000L, removal.bankedTimeMs)
                assertEquals(listOf("kept2", "kept1"), chapterIds())
            }
        }

    @Test
    fun `not in library with every title saved finds nothing`() =
        runTest {
            withHistory {
                db.save(a)
                open(a, "c1", at = 1_000L)

                assertNothingRemoved(history.clear(HistoryClearRange.NotInLibrary, now, startOfToday).value())
                assertEquals(listOf("c1"), chapterIds())
            }
        }

    @Test
    fun `everything removes all rows and zeroes the bank`() =
        runTest {
            withHistory(cap = 3) {
                for (i in 1..5) {
                    open(a, "c$i", at = i * 1_000L)
                    read(a, "c$i", 1_000L)
                }
                assertEquals(2_000L, bank())

                val removal = history.clear(HistoryClearRange.Everything, now, startOfToday).value()

                assertEquals(listOf("c5", "c4", "c3"), removal.chapters())
                assertEquals(0L, removal.bankedTimeMs)
                assertEquals(2_000L, removal.zeroedBankMs)
                assertEquals(0L, rowCount())
                assertEquals(0L, bank())
                assertEquals(0L, total())
            }
        }

    @Test
    fun `everything with only banked time still zeroes it`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L)
                read(a, "c1", 6_000L)
                history.removeTitle(a).value()

                val removal = history.clear(HistoryClearRange.Everything, now, startOfToday).value()

                assertEquals(emptyList(), removal.records)
                assertEquals(6_000L, removal.zeroedBankMs)
                assertEquals(false, removal.isEmpty)
                assertEquals(0L, bank())
            }
        }

    @Test
    fun `everything on an empty history finds nothing and writes nothing`() =
        runTest {
            withHistory {
                val heard = watch()

                assertNothingRemoved(history.clear(HistoryClearRange.Everything, now, startOfToday).value())

                assertEquals(0, heard())
            }
        }

    @Test
    fun `a removal that finds nothing changes nothing and wakes nobody`() =
        runTest {
            withHistory {
                db.save(a)
                open(a, "recent-saved", at = now - 20 * hour)
                val before = snapshot()
                val heard = watch()

                assertNothingRemoved(history.remove(record(b, "gone", at = 1L)).value())
                assertNothingRemoved(history.removeTitle(b).value())
                assertNothingRemoved(history.clear(HistoryClearRange.Last2Hours, now, startOfToday).value())
                assertNothingRemoved(history.clear(HistoryClearRange.Today, now, startOfToday).value())
                assertNothingRemoved(history.clear(HistoryClearRange.NotInLibrary, now, startOfToday).value())

                assertEquals(before, snapshot())
                assertEquals(0, heard())
            }
        }

    @Test
    fun `removed records come back newest first with their rating`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L, rating = ContentRating.Mature)
                open(b, "c2", at = 3_000L, rating = ContentRating.Restricted)
                open(a, "c3", at = 2_000L)

                val removal = history.clear(HistoryClearRange.Everything, now, startOfToday).value()

                assertEquals(listOf("c2", "c3", "c1"), removal.chapters())
                assertEquals(listOf(ContentRating.Restricted, null, ContentRating.Mature), removal.records.map { it.contentRating })
            }
        }

    @Test
    fun `the total does not drop for any removal but everything`() =
        runTest {
            withHistory {
                db.save(a)
                for ((i, series) in listOf(a, b, SeriesRef("other", "a")).withIndex()) {
                    open(series, "c1", at = now - (i + 1) * hour)
                    read(series, "c1", 1_000L * (i + 1))
                }
                val before = total()

                history.remove(history.recordsFor(a).single()).value()
                assertEquals(before, total())
                history.removeTitle(b).value()
                assertEquals(before, total())
                history.clear(HistoryClearRange.NotInLibrary, now, startOfToday).value()
                assertEquals(before, total())
                assertTrue(rowCount() == 0L)
                assertNull(row(a, "c1"))
            }
        }
}
