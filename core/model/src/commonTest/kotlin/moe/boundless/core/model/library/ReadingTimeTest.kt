package moe.boundless.core.model.library

import kotlin.test.Test
import kotlin.test.assertEquals

class ReadingTimeTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    @Test
    fun `small times are minutes and hours`() {
        assertEquals("0m", ReadingTime.format(0))
        assertEquals("0m", ReadingTime.format(-5))
        assertEquals("<1m", ReadingTime.format(59_999))
        assertEquals("45m", ReadingTime.format(45 * minute))
        assertEquals("2h", ReadingTime.format(2 * hour))
        assertEquals("5h 20m", ReadingTime.format(5 * hour + 20 * minute))
    }

    @Test
    fun `a day or more splits into days`() {
        assertEquals("11d 4h 8m", ReadingTime.format(268 * hour + 8 * minute))
        assertEquals("1d", ReadingTime.format(day))
        assertEquals("1d 30m", ReadingTime.format(day + 30 * minute))
    }

    @Test
    fun `months and years come in at thirty and three hundred sixty five days`() {
        assertEquals("1mo", ReadingTime.format(30 * day))
        assertEquals("1mo 5d 3h", ReadingTime.format(35 * day + 3 * hour))
        assertEquals("1y", ReadingTime.format(365 * day))
        assertEquals("1y 2mo 3d", ReadingTime.format(365 * day + 63 * day + 4 * hour))
        assertEquals("1y 5d", ReadingTime.format(370 * day))
    }
}
