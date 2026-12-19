package moe.boundless.kmp.reader.chrome

import moe.boundless.feature.reader.rules.BatteryReading
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ported from `reader_info_bar_battery_test.dart`, for Android, which reports exact values. */
class BatteryRulesTest {
    @Test
    fun `android shows every level exactly`() {
        assertEquals("55%", BatteryRules.label(55))
        assertEquals("54%", BatteryRules.label(54))
        assertEquals("100%", BatteryRules.label(100))
        assertEquals("0%", BatteryRules.label(0))
    }

    @Test
    fun `the spoken label never says about on android`() {
        assertEquals("Battery 55 percent", BatteryRules.spoken(BatteryReading(55)))
        assertEquals("Battery 54 percent, charging", BatteryRules.spoken(BatteryReading(54, charging = true)))
    }

    @Test
    fun `a good read replaces the value and stops`() {
        val step = BatteryRules.after(BatteryReading(80), BatteryReading(79), gaveUp = false)
        assertEquals(BatteryReading(79), step.value)
        assertFalse(step.retrySoon)
    }

    @Test
    fun `a lone failure keeps the last value and tries again soon`() {
        val step = BatteryRules.after(BatteryReading(80), reading = null, gaveUp = false)
        assertEquals(BatteryReading(80), step.value)
        assertTrue(step.retrySoon)
    }

    @Test
    fun `a transient first failure tries again with nothing shown`() {
        val step = BatteryRules.after(current = null, reading = null, gaveUp = false)
        assertNull(step.value)
        assertTrue(step.retrySoon)
    }

    @Test
    fun `giving up drops the value and stops reading`() {
        val step = BatteryRules.after(BatteryReading(80), reading = null, gaveUp = true)
        assertNull(step.value)
        assertFalse(step.retrySoon)
    }

    @Test
    fun `a charging state change is a new value`() {
        val step = BatteryRules.after(BatteryReading(80), BatteryReading(80, charging = true), gaveUp = false)
        assertEquals(BatteryReading(80, charging = true), step.value)
    }

    @Test
    fun `the retry waits three seconds`() {
        assertEquals(3000L, BatteryRules.RETRY_MILLIS)
    }

    @Test
    fun `the clock wakes just past the next minute`() {
        // 10 seconds and 250 ms into a minute.
        assertEquals(60_000L - 10_250L + 50L, ClockTick.delayMillis(1_700_000_000_000L - 1_700_000_000_000L % 60_000L + 10_250L))
    }

    @Test
    fun `on the boundary the clock waits a whole minute`() {
        val boundary = 1_700_000_040_000L
        assertEquals(60_050L, ClockTick.delayMillis(boundary - boundary % 60_000L))
    }

    @Test
    fun `the clock never lags a minute`() {
        listOf(0L, 1L, 59_999L, 60_000L, 123_456_789L, -5_000L).forEach { now ->
            val delay = ClockTick.delayMillis(now)
            assertTrue(delay in 51L..60_050L, "$now -> $delay")
            assertEquals(50L, (now + delay) % 60_000L, "$now")
        }
    }
}
