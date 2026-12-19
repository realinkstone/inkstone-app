package moe.boundless.feature.series

import moe.boundless.core.model.library.HistoryRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** About how long the unread chapters will take, from the time the reader spent on chapters they read through. */
class SeriesViewModelTimeLeftTest {
    private val minute = 60_000L

    private fun read(
        index: Int,
        minutes: Long,
        progress: Double = 1.0,
        series: moe.boundless.core.model.SeriesRef = SERIES,
    ) = HistoryRecord(
        series = series,
        chapterId = "c$index",
        sourceLabel = "Source",
        title = "A Series",
        chapterLabel = "Chapter $index",
        chapterIndex = index,
        chapterNumber = index.toDouble(),
        progressFraction = progress,
        timeReadMs = minutes * minute,
        isNovel = false,
        timestampEpochMillis = 1_000L + index,
        updatedAtEpochMillis = 1_000L + index,
        coverUrl = null,
    )

    @Test
    fun `three timed chapters give the average times the chapters left`() =
        runSeriesTest(chapters = chaptersOf(20)) {
            readingHistory.seed(read(1, 10), read(2, 10), read(3, 10))
            settle()

            assertEquals("About 3h 20m left", state.timeLeft)
        }

    @Test
    fun `chapters marked read are not counted as left`() =
        runSeriesTest(chapters = chaptersOf(20)) {
            readingHistory.seed(read(1, 10), read(2, 10), read(3, 10))
            readMarks.markRead(SERIES, listOf("c1", "c2", "c3", "c4", "c5", "c6", "c7", "c8", "c9", "c10", "c11", "c12", "c13", "c14"))
            settle()

            assertEquals("About 1h left", state.timeLeft)
        }

    @Test
    fun `too little reading gives no estimate`() =
        runSeriesTest(chapters = chaptersOf(20)) {
            readingHistory.seed(read(1, 10), read(2, 10))
            settle()

            assertNull(state.timeLeft)
        }

    @Test
    fun `a glance or an unfinished chapter is no sample`() =
        runSeriesTest(chapters = chaptersOf(20)) {
            readingHistory.seed(read(1, 10), read(2, 10), read(3, 10, progress = 0.3))
            settle()

            assertNull(state.timeLeft)
        }

    @Test
    fun `the option off hides the line and on shows it again`() =
        runSeriesTest(chapters = chaptersOf(20)) {
            readingHistory.seed(read(1, 10), read(2, 10), read(3, 10))
            settle()
            assertEquals("About 3h 20m left", state.timeLeft)

            statistics.update { it.copy(showReadingTimeEstimate = false) }
            settle()
            assertNull(state.timeLeft)

            statistics.update { it.copy(showReadingTimeEstimate = true) }
            settle()
            assertEquals("About 3h 20m left", state.timeLeft)
        }

    @Test
    fun `a title with none of its own borrows the average of the others of its medium`() =
        runSeriesTest(chapters = chaptersOf(10)) {
            val other =
                moe.boundless.core.model
                    .SeriesRef("other", "x")
            readingHistory.seed(read(1, 6, series = other), read(2, 6, series = other), read(3, 6, series = other))
            settle()

            assertEquals("About 1h left", state.timeLeft)
        }
}
