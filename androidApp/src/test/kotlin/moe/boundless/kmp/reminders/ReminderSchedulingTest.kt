package moe.boundless.kmp.reminders

import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The catch up check of an evening reminder: once, for one turned on after the slot, and never for a launch or another setting. */
class ReminderSchedulingTest {
    private fun at(hour: Int) = ZonedDateTime.of(2026, 11, 18, hour, 30, 0, 0, ZoneId.of("UTC"))

    @Test
    fun `a reminder turned on after the evening slot is checked soon`() {
        assertTrue(ReminderScheduling.catchesUp(wasOn = false, now = at(21)))
    }

    @Test
    fun `a reminder that was on already is not checked again by a launch after the slot`() {
        assertFalse(ReminderScheduling.catchesUp(wasOn = true, now = at(21)))
    }

    @Test
    fun `a reminder turned on before the slot waits for it`() {
        assertFalse(ReminderScheduling.catchesUp(wasOn = false, now = at(10)))
    }
}
