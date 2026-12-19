package moe.boundless.data.library.history

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.RecordResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The write side: one row per chapter, the reading time carried forward, the incognito rule and the stored rating. */
class ReadingRecorderTest {
    private val a = SeriesRef("src", "a")
    private val b = SeriesRef("src", "b")

    @Test
    fun `recording a chapter writes one row with everything the session knew`() =
        runTest {
            withHistory(startAt = 5_000L) {
                val result = history.record(session(a, "c7", number = 7.5, progress = 0.25, label = "Chapter 7.5", novel = true))

                assertEquals(RecordResult.Recorded, result.value())
                val row = row(a, "c7")!!
                assertEquals("Source src", row.sourceLabel)
                assertEquals("Title a", row.title)
                assertEquals("Chapter 7.5", row.subtitle)
                assertEquals(7L, row.chapterIndex)
                assertEquals(7.5, row.chapterNumber)
                assertEquals(0.25, row.progressFraction)
                assertEquals(1L, row.isNovel)
                assertEquals("https://example.org/a.png", row.coverUrl)
                assertEquals(0L, row.timeReadMs)
            }
        }

    @Test
    fun `the timestamp and the update time are both now`() =
        runTest {
            withHistory(startAt = 5_000L) {
                open(a, "c1")

                assertEquals(5_000L, row(a, "c1")!!.timestampEpochMillis)
                assertEquals(5_000L, row(a, "c1")!!.updatedAtEpochMillis)
            }
        }

    @Test
    fun `recording a chapter again keeps one row and moves its place and time stamp`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L, progress = 0.1)
                open(a, "c1", at = 9_000L, progress = 0.6)

                assertEquals(1L, rowCount())
                assertEquals(0.6, row(a, "c1")!!.progressFraction)
                assertEquals(9_000L, row(a, "c1")!!.timestampEpochMillis)
            }
        }

    @Test
    fun `a rewrite carries the reading time of the chapter forward`() =
        runTest {
            withHistory {
                open(a, "c5", at = 1_000L)
                read(a, "c5", 60_000L)
                open(a, "c5", at = 2_000L, progress = 0.9)

                assertEquals(60_000L, row(a, "c5")!!.timeReadMs)
                open(a, "c5", at = 3_000L, progress = 1.0)
                assertEquals(60_000L, row(a, "c5")!!.timeReadMs)
            }
        }

    @Test
    fun `a chapter that was never timed starts at zero and another chapter does not lend its time`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L)
                read(a, "c1", 5_000L)
                open(a, "c2", at = 2_000L)

                assertEquals(0L, row(a, "c2")!!.timeReadMs)
                assertEquals(5_000L, row(a, "c1")!!.timeReadMs)
            }
        }

    @Test
    fun `two chapters with the same label stay two rows`() =
        runTest {
            withHistory {
                open(a, "ch1", label = "Chapter", at = 1_000L)
                open(a, "ch10", label = "Chapter", at = 2_000L)

                assertEquals(listOf("ch10", "ch1"), chapterIds())
            }
        }

    @Test
    fun `the same chapter id in two titles or two sources is two rows`() =
        runTest {
            withHistory {
                val other = SeriesRef("elsewhere", "a")
                open(a, "c1", at = 1_000L)
                open(b, "c1", at = 2_000L)
                open(other, "c1", at = 3_000L)

                assertEquals(3L, rowCount())
                assertEquals(listOf("c1"), history.recordsFor(a).map { it.chapterId })
                assertEquals(listOf(other), history.recordsFor(other).map { it.series })
            }
        }

    @Test
    fun `a chapter without a number is stored without one`() =
        runTest {
            withHistory {
                open(a, "c1", number = null)

                assertNull(row(a, "c1")!!.chapterNumber)
                assertNull(history.recordsFor(a).single().chapterNumber)
            }
        }

    @Test
    fun `a progress outside zero to one is stored inside it and a broken one as zero`() =
        runTest {
            withHistory {
                open(a, "over", progress = 1.0000001, at = 1_000L)
                open(a, "under", progress = -0.2, at = 2_000L)
                open(a, "nan", progress = Double.NaN, at = 3_000L)

                assertEquals(1.0, row(a, "over")!!.progressFraction)
                assertEquals(0.0, row(a, "under")!!.progressFraction)
                assertEquals(0.0, row(a, "nan")!!.progressFraction)
            }
        }

    @Test
    fun `incognito for the session writes nothing and says so`() =
        runTest {
            withHistory {
                incognito.set(true)

                val result = history.record(session(a, "c1"))

                assertEquals(RecordResult.Incognito, result.value())
                assertEquals(0L, rowCount())
            }
        }

    @Test
    fun `incognito for the source writes nothing and says so`() =
        runTest {
            withHistory {
                val result = history.record(session(a, "c1", alwaysIncognito = true))

                assertEquals(RecordResult.Incognito, result.value())
                assertEquals(0L, rowCount())
            }
        }

    @Test
    fun `an incognito session leaves the row that was there alone`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L, progress = 0.2)
                incognito.set(true)

                history.record(session(a, "c1", progress = 0.9))

                assertEquals(0.2, row(a, "c1")!!.progressFraction)
                assertEquals(1_000L, row(a, "c1")!!.timestampEpochMillis)
            }
        }

    @Test
    fun `turning incognito off records again`() =
        runTest {
            withHistory {
                incognito.set(true)
                history.record(session(a, "c1"))
                incognito.set(false)

                assertEquals(RecordResult.Recorded, history.record(session(a, "c1")).value())
                assertEquals(1L, rowCount())
            }
        }

    @Test
    fun `every rating round trips through the stored text`() =
        runTest {
            withHistory {
                val expected =
                    mapOf("m" to ContentRating.Mature, "r" to ContentRating.Restricted, "u" to ContentRating.Unknown, "n" to null)
                var at = 1_000L
                for ((id, rating) in expected) open(a, id, rating = rating, at = at++)

                assertEquals("mature", row(a, "m")!!.contentRating)
                assertEquals("restricted", row(a, "r")!!.contentRating)
                assertEquals("unknown", row(a, "u")!!.contentRating)
                assertNull(row(a, "n")!!.contentRating)
                for ((id, rating) in expected) {
                    assertEquals(rating, history.recordsFor(a).single { it.chapterId == id }.contentRating, id)
                }
            }
        }

    @Test
    fun `a stored rating text this build does not know reads as none`() =
        runTest {
            withHistory {
                open(a, "c1", rating = ContentRating.Mature)
                sqlite.execute(null, "UPDATE readingHistoryEntity SET contentRating = 'banana'", 0)

                assertNull(history.recordsFor(a).single().contentRating)
                assertNull(
                    history.records
                        .first()
                        .single()
                        .contentRating,
                )
            }
        }

    @Test
    fun `a stored rating in other letter case still reads`() =
        runTest {
            withHistory {
                open(a, "c1")
                sqlite.execute(null, "UPDATE readingHistoryEntity SET contentRating = 'Mature'", 0)

                assertEquals(ContentRating.Mature, history.recordsFor(a).single().contentRating)
            }
        }

    @Test
    fun `a rewrite takes the rating of the new session even when it has none`() =
        runTest {
            withHistory {
                open(a, "c1", rating = ContentRating.Mature, at = 1_000L)
                open(a, "c1", rating = ContentRating.Restricted, at = 2_000L)
                assertEquals("restricted", row(a, "c1")!!.contentRating)

                open(a, "c1", rating = null, at = 3_000L)
                assertNull(row(a, "c1")!!.contentRating)
            }
        }

    @Test
    fun `reading time adds up and gives the new total of the row`() =
        runTest {
            withHistory {
                open(a, "c1")

                assertEquals(90_000L, read(a, "c1", 90_000L))
                assertEquals(105_000L, read(a, "c1", 15_000L))
                assertEquals(105_000L, row(a, "c1")!!.timeReadMs)
            }
        }

    @Test
    fun `reading time ignores zero and a negative delta`() =
        runTest {
            withHistory {
                open(a, "c1")
                read(a, "c1", 1_000L)

                assertNull(read(a, "c1", 0L))
                assertNull(read(a, "c1", -500L))
                assertEquals(1_000L, row(a, "c1")!!.timeReadMs)
            }
        }

    @Test
    fun `reading time ignores a chapter with no row and never makes one`() =
        runTest {
            withHistory {
                open(a, "c1")
                read(a, "c1", 1_000L)

                assertNull(read(a, "gone", 5_000L))
                assertNull(read(b, "c1", 5_000L))
                assertNull(read(SeriesRef("other", "a"), "c1", 5_000L))
                assertEquals(1L, rowCount())
                assertEquals(1_000L, row(a, "c1")!!.timeReadMs)
            }
        }

    @Test
    fun `reading time is dropped while incognito is on for the session or the source`() =
        runTest {
            withHistory {
                open(a, "c1")
                incognito.set(true)
                assertNull(read(a, "c1", 5_000L))
                incognito.set(false)

                val bySource = history.addReadingTime(ChapterRef(a, "c1"), 5_000L, sourceAlwaysIncognito = true)

                assertNull(bySource.value())
                assertEquals(0L, row(a, "c1")!!.timeReadMs)
            }
        }

    @Test
    fun `reading time leaves the time stamp and the update time of the row alone`() =
        runTest {
            withHistory {
                open(a, "c1", at = 2_000L)
                clock.advanceTo(8_000L)

                read(a, "c1", 5_000L)

                assertEquals(2_000L, row(a, "c1")!!.timestampEpochMillis)
                assertEquals(2_000L, row(a, "c1")!!.updatedAtEpochMillis)
            }
        }

    @Test
    fun `reading time never revives a row that aged out`() =
        runTest {
            withHistory(cap = 2) {
                open(a, "old", at = 1_000L)
                open(a, "mid", at = 2_000L)
                open(a, "new", at = 3_000L)
                assertEquals(listOf("new", "mid"), chapterIds())

                assertNull(read(a, "old", 7_000L))

                assertEquals(listOf("new", "mid"), chapterIds())
                assertEquals(0L, bank())
            }
        }
}
