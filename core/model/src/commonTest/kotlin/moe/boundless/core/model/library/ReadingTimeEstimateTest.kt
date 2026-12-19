package moe.boundless.core.model.library

import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReadingTimeEstimateTest {
    private fun record(
        id: String,
        timeMs: Long,
        progress: Double = 1.0,
        novel: Boolean = false,
        title: String = "a",
    ) = HistoryRecord(
        series = SeriesRef("ext", title),
        chapterId = id,
        sourceLabel = "Ext",
        title = title,
        chapterLabel = id,
        chapterIndex = 0,
        chapterNumber = null,
        progressFraction = progress,
        timeReadMs = timeMs,
        isNovel = novel,
        timestampEpochMillis = 0,
        updatedAtEpochMillis = 0,
        coverUrl = null,
    )

    private val minute = 60_000L

    @Test
    fun `a glance or an unfinished chapter is no sample`() {
        assertFalse(ReadingTimeEstimate.isTimedSample(record("1", 19_999)))
        assertFalse(ReadingTimeEstimate.isTimedSample(record("1", 5 * minute, progress = 0.5)))
        assertTrue(ReadingTimeEstimate.isTimedSample(record("1", 20_000)))
        assertTrue(ReadingTimeEstimate.isTimedSample(record("1", minute, progress = 0.0)))
        assertTrue(ReadingTimeEstimate.isTimedSample(record("1", minute, progress = 0.8)))
    }

    @Test
    fun `the average needs three samples`() {
        val two = listOf(record("1", 2 * minute), record("2", 4 * minute))
        assertNull(ReadingTimeEstimate.averageChapterMs(two))
        assertEquals(3 * minute, ReadingTimeEstimate.averageChapterMs(two + record("3", 3 * minute)))
        assertEquals(3 * minute, ReadingTimeEstimate.averageChapterMs(two, minSamples = 2))
    }

    @Test
    fun `a title uses its own average and falls back on the medium`() {
        val own = listOf(record("1", 10 * minute), record("2", 10 * minute), record("3", 10 * minute))
        val others = (1..3).map { record("x$it", 4 * minute, title = "b") }
        val novels = (1..3).map { record("n$it", 20 * minute, novel = true, title = "n") }

        assertEquals(50 * minute, ReadingTimeEstimate.timeLeftMs(own, own + others + novels, isNovel = false, unreadChapters = 5))
        assertEquals(20 * minute, ReadingTimeEstimate.timeLeftMs(emptyList(), others + novels, isNovel = false, unreadChapters = 5))
        assertEquals(100 * minute, ReadingTimeEstimate.timeLeftMs(emptyList(), others + novels, isNovel = true, unreadChapters = 5))
    }

    @Test
    fun `nothing unread or nothing to average gives no estimate`() {
        val own = (1..3).map { record("$it", minute) }
        assertNull(ReadingTimeEstimate.timeLeftMs(own, own, isNovel = false, unreadChapters = 0))
        assertNull(ReadingTimeEstimate.timeLeftMs(emptyList(), emptyList(), isNovel = false, unreadChapters = 4))
        assertNull(ReadingTimeEstimate.label(emptyList(), emptyList(), isNovel = false, unreadChapters = 4))
    }

    @Test
    fun `the words follow the Flutter rounding`() {
        assertEquals("Under 1m left", ReadingTimeEstimate.format(20_000))
        assertEquals("About 7m left", ReadingTimeEstimate.format(7 * minute))
        assertEquals("About 40m left", ReadingTimeEstimate.format(41 * minute))
        assertEquals("About 1h left", ReadingTimeEstimate.format(58 * minute))
        assertEquals("About 3h left", ReadingTimeEstimate.format(180 * minute))
        assertEquals("About 2h 30m left", ReadingTimeEstimate.format(151 * minute))
        assertEquals("About 12h left", ReadingTimeEstimate.format(12 * 60 * minute + 20 * minute))
        assertEquals("About 2d left", ReadingTimeEstimate.format(48 * 60 * minute))
        assertEquals("About 2d 4h left", ReadingTimeEstimate.format((52 * 60 + 10) * minute))
    }

    @Test
    fun `the period stores the Flutter names and an unknown name reads as a week`() {
        assertEquals(listOf("week", "month", "threeMonths", "allTime"), StatisticsPeriod.entries.map { it.storedName })
        assertEquals(StatisticsPeriod.ThreeMonths, StatisticsPeriod.of("threeMonths"))
        assertEquals(StatisticsPeriod.Week, StatisticsPeriod.of("soon"))
        assertEquals(null, StatisticsPeriod.AllTime.days)
        assertEquals(90, StatisticsPeriod.ThreeMonths.days)
    }
}
