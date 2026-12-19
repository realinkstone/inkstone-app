package moe.boundless.kmp.series.page

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChapterDatesTest {
    private val now = 1_800_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    /** Names which form was asked for and with what, so a test sees both the choice and the arguments. */
    private class RecordingFormats : ChapterDateFormats {
        val calls = mutableListOf<String>()

        override fun relative(
            timeMillis: Long,
            nowMillis: Long,
        ): String {
            calls += "relative $timeMillis $nowMillis"
            return "relative"
        }

        override fun absolute(timeMillis: Long): String {
            calls += "absolute $timeMillis"
            return "absolute"
        }
    }

    private fun text(
        time: Long?,
        formats: ChapterDateFormats = RecordingFormats(),
    ) = chapterDateText(time, now, formats)

    @Test
    fun `a chapter without a time shows no date`() {
        assertNull(text(null))
    }

    @Test
    fun `a zero or negative time shows no date`() {
        assertNull(text(0L))
        assertNull(text(-5L))
    }

    @Test
    fun `a chapter from this morning is written relative to now`() {
        assertEquals("relative", text(now - 3 * hour))
        assertEquals("relative", text(now - minute))
    }

    @Test
    fun `a chapter from six days ago is still relative`() {
        assertEquals("relative", text(now - 6 * day - 23 * hour))
    }

    @Test
    fun `a chapter exactly a week old is a locale date`() {
        assertEquals("absolute", text(now - 7 * day))
    }

    @Test
    fun `an older chapter is a locale date`() {
        assertEquals("absolute", text(now - 8 * day))
        assertEquals("absolute", text(now - 400 * day))
    }

    @Test
    fun `a scheduled release within a week is relative and a later one is a date`() {
        assertEquals("relative", text(now + 2 * day))
        assertEquals("absolute", text(now + 9 * day))
    }

    @Test
    fun `the relative writer gets the time and now and the other is not asked`() {
        val formats = RecordingFormats()
        text(now - hour, formats)
        assertEquals(listOf("relative ${now - hour} $now"), formats.calls)
    }

    @Test
    fun `the date writer gets the time and the relative one is not asked`() {
        val formats = RecordingFormats()
        text(now - 30 * day, formats)
        assertEquals(listOf("absolute ${now - 30 * day}"), formats.calls)
    }

    @Test
    fun `no writer is asked when there is no time`() {
        val formats = RecordingFormats()
        text(null, formats)
        assertEquals(emptyList(), formats.calls)
    }

    @Test
    fun `the limit is a week in milliseconds`() {
        assertEquals(7 * day, RELATIVE_DATE_LIMIT_MILLIS)
    }
}
