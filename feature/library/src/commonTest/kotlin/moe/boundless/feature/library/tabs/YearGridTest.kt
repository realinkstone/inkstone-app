package moe.boundless.feature.library.tabs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The year grid: week edges, levels and the days that are not in it yet. */
class YearGridTest {
    // 2026-12-02 is a Wednesday: epoch day 20789.
    private val wednesday = 20_789
    private val minute = 60_000L

    private fun grid(perDay: Map<Int, Long> = emptyMap()) = YearGrid.build(perDay, wednesday)

    @Test
    fun `a grid is 53 weeks of seven days`() {
        val weeks = grid().weeks
        assertEquals(YearGrid.WEEKS, weeks.size)
        assertTrue(weeks.all { it.size == 7 })
    }

    @Test
    fun `weeks start on Monday and days after today are future`() {
        val last = grid().weeks.last()
        assertEquals(wednesday - 2, last[0].epochDay)
        assertEquals(wednesday, last[2].epochDay)
        assertTrue(last[2].isToday)
        assertTrue(last[3].isFuture)
        assertTrue(last[6].isFuture)
        assertTrue(last.take(3).none { it.isFuture })
    }

    @Test
    fun `the first column starts 52 weeks before this Monday`() {
        assertEquals(wednesday - 2 - 52 * 7, grid().weeks.first()[0].epochDay)
    }

    @Test
    fun `an unread day is level 0 and a read one 1 to 4`() {
        val heat = grid(mapOf(wednesday to 30 * minute, wednesday - 1 to 5 * minute))
        val last = heat.weeks.last()
        assertEquals(4, last[2].level)
        assertEquals(1, last[1].level)
        assertEquals(0, last[0].level)
        assertEquals(2, heat.daysRead)
    }

    @Test
    fun `a day read with no time recorded is level 1`() {
        val heat = grid(mapOf(wednesday to 0L, wednesday - 1 to 20 * minute))
        assertEquals(1, heat.weeks.last()[2].level)
        assertEquals(4, heat.weeks.last()[1].level)
    }

    @Test
    fun `levels split the busiest day in quarters`() {
        assertEquals(1, YearGrid.level(25, 100))
        assertEquals(2, YearGrid.level(26, 100))
        assertEquals(2, YearGrid.level(50, 100))
        assertEquals(3, YearGrid.level(51, 100))
        assertEquals(4, YearGrid.level(100, 100))
    }

    @Test
    fun `days older than the grid are not counted`() {
        val heat = grid(mapOf(wednesday - 400 to 10 * minute))
        assertTrue(heat.isEmpty)
    }
}
