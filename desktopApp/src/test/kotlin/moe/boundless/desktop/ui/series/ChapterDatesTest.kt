package moe.boundless.desktop.ui.series

import java.time.ZoneOffset
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The dates of the chapter rows. */
class ChapterDatesTest {
    @Test
    fun `dates are relative for a week and absolute after it`() {
        val now = SeriesFixtures.NOW
        val minute = 60_000L
        val hour = 60 * minute
        val day = 24 * hour
        assertEquals("Just now", ChapterDates.relative(now - 30_000, now))
        assertEquals("5 min ago", ChapterDates.relative(now - 5 * minute, now))
        assertEquals("3 hr ago", ChapterDates.relative(now - 3 * hour, now))
        assertEquals("Yesterday", ChapterDates.relative(now - day, now))
        assertEquals("2 days ago", ChapterDates.relative(now - 2 * day, now))
        assertEquals("Tomorrow", ChapterDates.relative(now + day, now))
        assertEquals("in 3 hr", ChapterDates.relative(now + 3 * hour, now))
        assertEquals("in 4 days", ChapterDates.relative(now + 4 * day, now))

        assertNull(ChapterDates.text(null, now))
        assertNull(ChapterDates.text(0L, now))
        assertNull(ChapterDates.text(-5L, now))
        assertEquals("2 days ago", ChapterDates.text(now - 2 * day, now))
        assertEquals("Oct 25, 2023", ChapterDates.text(now - 20 * day, now, ZoneOffset.UTC, Locale.US))
        assertEquals("in 3 hr", ChapterDates.text(now + 3 * hour, now), "a scheduled release follows the same rule")
    }
}
