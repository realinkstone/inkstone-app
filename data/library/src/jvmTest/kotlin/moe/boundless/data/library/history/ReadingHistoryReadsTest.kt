package moe.boundless.data.library.history

import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.data.library.HistoryHead
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The read side: the rows newest first, the furthest chapter, the place in a chapter and the total time. */
class ReadingHistoryReadsTest {
    private val a = SeriesRef("src", "a")
    private val b = SeriesRef("src", "b")

    @Test
    fun `records come newest first and carry every field`() =
        runTest {
            withHistory {
                open(a, "c1", number = 1.0, at = 1_000L, progress = 0.3, label = "One")
                open(b, "c2", number = 2.0, at = 3_000L)
                open(a, "c3", number = 3.0, at = 2_000L)

                val records = history.records.first()

                assertEquals(listOf("c2", "c3", "c1"), records.map { it.chapterId })
                val oldest = records.last()
                assertEquals(a, oldest.series)
                assertEquals("Source src", oldest.sourceLabel)
                assertEquals("Title a", oldest.title)
                assertEquals("One", oldest.chapterLabel)
                assertEquals(1, oldest.chapterIndex)
                assertEquals(1.0, oldest.chapterNumber)
                assertEquals(0.3, oldest.progressFraction)
                assertEquals(false, oldest.isNovel)
                assertEquals(1_000L, oldest.timestampEpochMillis)
                assertEquals(1_000L, oldest.updatedAtEpochMillis)
                assertEquals("https://example.org/a.png", oldest.coverUrl)
                assertNull(oldest.contentRating)
            }
        }

    @Test
    fun `the head is the newest row with the count of rows`() =
        runTest {
            withHistory {
                assertEquals(HistoryHead(null, 0), history.head.first())
                open(a, "c1", at = 1_000L)
                open(b, "c2", at = 3_000L)
                open(a, "c3", at = 2_000L)

                val head = history.head.first()

                assertEquals("c2", head.newest?.chapterId)
                assertEquals(3, head.rows)
            }
        }

    @Test
    fun `the rows of one title are watched apart from the rest`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L)
                open(b, "c2", at = 3_000L)
                open(a, "c3", at = 2_000L)

                assertEquals(listOf("c3", "c1"), history.observeSeries(a).first().map { it.chapterId })
            }
        }

    @Test
    fun `rows read at the same moment come in a fixed order by source title and chapter`() =
        runTest {
            withHistory(startAt = 4_000L) {
                open(b, "c2")
                open(a, "c9")
                open(a, "c1")

                assertEquals(listOf("c1", "c9", "c2"), history.records.first().map { it.chapterId })
            }
        }

    @Test
    fun `an empty history reads as an empty list`() =
        runTest {
            withHistory {
                assertEquals(emptyList(), history.records.first())
                assertEquals(emptyList(), history.recordsFor(a))
                assertNull(history.anchorFor(a))
                assertNull(history.positionOf(ChapterRef(a, "c1")))
                assertEquals(0L, history.totalTimeReadMs.first())
            }
        }

    @Test
    fun `records of a title are keyed by source and manga ids and come newest first`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L)
                open(a, "c2", at = 3_000L)
                open(a, "c3", at = 2_000L)
                open(b, "c1", at = 4_000L)
                open(SeriesRef("other", "a"), "c1", at = 5_000L)

                assertEquals(listOf("c2", "c3", "c1"), history.recordsFor(a).map { it.chapterId })
                assertEquals(listOf(b), history.recordsFor(b).map { it.series })
                assertEquals(emptyList(), history.recordsFor(SeriesRef("src", "none")))
            }
        }

    @Test
    fun `the anchor is the furthest chapter and not the one opened last`() =
        runTest {
            withHistory {
                open(a, "c20", number = 20.0, at = 1_000L, progress = 0.4, label = "Chapter 20")
                open(a, "c3", number = 3.0, at = 9_000L, label = "Chapter 3")

                val anchor = history.anchorFor(a)!!

                assertEquals("c20", anchor.chapterId)
                assertEquals(20.0, anchor.chapterNumber)
                assertEquals("Chapter 20", anchor.chapterLabel)
                assertEquals(20, anchor.chapterIndex)
                assertEquals(0.4, anchor.progressFraction)
                assertEquals(1_000L, anchor.timestampEpochMillis)
                assertEquals("c3", history.recordsFor(a).first().chapterId)
            }
        }

    @Test
    fun `the anchor picks the highest number of that title only`() =
        runTest {
            withHistory {
                open(a, "c9", number = 9.0, at = 1_000L)
                open(a, "c3", number = 3.0, at = 2_000L)
                open(b, "c20", number = 20.0, at = 3_000L)

                assertEquals("c9", history.anchorFor(a)?.chapterId)
                assertNull(history.anchorFor(SeriesRef("src", "none")))
            }
        }

    @Test
    fun `of equal numbers the newest is the anchor`() =
        runTest {
            withHistory {
                open(a, "early", number = 5.0, at = 1_000L)
                open(a, "late", number = 5.0, at = 3_000L)
                open(a, "mid", number = 5.0, at = 2_000L)

                assertEquals("late", history.anchorFor(a)?.chapterId)
            }
        }

    @Test
    fun `a chapter without a number is the anchor only when none has one`() =
        runTest {
            withHistory {
                open(a, "blank-old", number = null, at = 1_000L)
                open(a, "blank-new", number = null, at = 2_000L)
                assertEquals("blank-new", history.anchorFor(a)?.chapterId)

                open(a, "numbered", number = 0.5, at = 500L)
                assertEquals("numbered", history.anchorFor(a)?.chapterId)
            }
        }

    @Test
    fun `the place in a chapter is its progress and time or nothing`() =
        runTest {
            withHistory {
                open(a, "c1", progress = 0.75)
                read(a, "c1", 42_000L)

                val place = history.positionOf(ChapterRef(a, "c1"))!!

                assertEquals(0.75, place.progressFraction)
                assertEquals(42_000L, place.timeReadMs)
                assertNull(history.positionOf(ChapterRef(a, "c2")))
                assertNull(history.positionOf(ChapterRef(b, "c1")))
            }
        }

    @Test
    fun `the total is the time of the rows plus the bank`() =
        runTest {
            withHistory {
                open(a, "c1", at = 1_000L)
                open(a, "c2", at = 2_000L)
                read(a, "c1", 5_000L)
                read(a, "c2", 7_000L)
                history.remove(history.records.first().last()).value()

                assertEquals(7_000L, rowTime())
                assertEquals(5_000L, bank())
                assertEquals(12_000L, history.totalTimeReadMs.first())
            }
        }

    @Test
    fun `the total follows reading and does not drop when history does`() =
        runTest {
            withHistory {
                history.totalTimeReadMs.test {
                    assertEquals(0L, awaitItem())
                    open(a, "c1", at = 1_000L)
                    read(a, "c1", 60_000L)
                    assertEquals(60_000L, awaitMatching { it == 60_000L })

                    history.removeTitle(a).value()
                    open(b, "c1", at = 2_000L)
                    read(b, "c1", 1_000L)
                    assertEquals(61_000L, awaitMatching { it == 61_000L })

                    history.clear(HistoryClearRange.Everything, 9_000L, 0L).value()
                    assertEquals(0L, awaitMatching { it == 0L })
                    cancelAndIgnoreRemainingEvents()
                }
            }
        }

    @Test
    fun `the records flow gives the list now and again after each change`() =
        runTest {
            withHistory {
                history.records.test {
                    assertEquals(emptyList(), awaitItem())
                    open(a, "c1", at = 1_000L)
                    assertEquals(listOf("c1"), awaitMatching { it.size == 1 }.map { it.chapterId })
                    open(b, "c2", at = 2_000L)
                    assertEquals(listOf("c2", "c1"), awaitMatching { it.size == 2 }.map { it.chapterId })
                    history.removeTitle(a).value()
                    assertEquals(listOf("c2"), awaitMatching { it.size == 1 }.map { it.chapterId })
                    cancelAndIgnoreRemainingEvents()
                }
            }
        }

    @Test
    fun `the anchor flow follows the furthest chapter and ignores a lower chapter and a time tick`() =
        runTest {
            withHistory {
                history.observeAnchor(a).test {
                    assertNull(awaitItem())
                    open(a, "c5", number = 5.0, at = 1_000L, progress = 0.5)
                    assertEquals("c5", awaitItem()?.chapterId)

                    // Neither of these moves the anchor, so the next thing heard is the move to chapter 8.
                    open(a, "c2", number = 2.0, at = 2_000L)
                    read(a, "c5", 9_000L)
                    open(a, "c8", number = 8.0, at = 3_000L)
                    assertEquals("c8", awaitItem()?.chapterId)

                    history.removeTitle(a).value()
                    assertNull(awaitItem())
                    cancelAndIgnoreRemainingEvents()
                }
            }
        }

    @Test
    fun `the anchor flow of another title hears nothing from this one`() =
        runTest {
            withHistory {
                history.observeAnchor(b).test {
                    assertNull(awaitItem())
                    open(a, "c1", number = 1.0, at = 1_000L)
                    open(b, "c7", number = 7.0, at = 2_000L)
                    assertEquals("c7", awaitMatching { it != null }?.chapterId)
                    cancelAndIgnoreRemainingEvents()
                }
            }
        }
}
