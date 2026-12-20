package moe.boundless.feature.library.tabs

import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReadingDaysHoursTest {
    private val utc = TimeZone.UTC
    private val hour = 3_600_000L
    private val day = 24 * hour

    @Test
    fun `hours kept put the time on the day it was read and not the day of the last read`() {
        val hours = mapOf(10 * day / hour to 60_000L, 12 * day / hour to 90_000L)

        val perDay = ReadingDays.perDayWithHours(emptyList(), hours, utc)

        assertEquals(60_000L, perDay[10])
        assertEquals(90_000L, perDay[12])
        assertEquals(null, perDay[11])
    }

    @Test
    fun `a day opened with no time in it is still a day read`() {
        val perDay = ReadingDays.perDayWithHours(emptyList(), mapOf(5 * day / hour to 0L), utc)

        assertTrue(5 in perDay.keys)
    }

    @Test
    fun `with nothing kept the rows stand as before`() {
        assertEquals(ReadingDays.perDay(emptyList(), utc), ReadingDays.perDayWithHours(emptyList(), emptyMap(), utc))
    }
}
