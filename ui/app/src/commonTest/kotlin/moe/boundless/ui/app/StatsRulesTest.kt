package moe.boundless.ui.app

import moe.boundless.ui.app.stats.WeekChange
import moe.boundless.ui.app.stats.hour
import kotlin.test.Test
import kotlin.test.assertEquals

class StatsRulesTest {
    @Test
    fun `a week read half as long as the last is down 50 percent`() = assertEquals(50, WeekChange.percent(thisWeek = 60, lastWeek = 120))

    @Test
    fun `a week read three times as long is up 200 percent`() = assertEquals(200, WeekChange.percent(thisWeek = 360, lastWeek = 120))

    @Test
    fun `nothing last week gives no percent`() = assertEquals(0, WeekChange.percent(thisWeek = 360, lastWeek = 0))

    @Test
    fun `hours are a 24 hour clock`() {
        assertEquals("00:00", hour(0))
        assertEquals("21:00", hour(21))
    }
}
