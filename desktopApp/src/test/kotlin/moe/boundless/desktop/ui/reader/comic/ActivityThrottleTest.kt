package moe.boundless.desktop.ui.reader.comic

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ActivityThrottleTest {
    private var now = 10_000L
    private val throttle = ActivityThrottle({ now })

    @Test
    fun `the first ask is due`() {
        assertTrue(throttle.due())
    }

    @Test
    fun `a second ask in the same quarter second is not`() {
        throttle.due()
        now += 100
        assertFalse(throttle.due())
        now += 100
        assertFalse(throttle.due())
    }

    @Test
    fun `an ask after the interval is due again`() {
        throttle.due()
        now += 250
        assertTrue(throttle.due())
        now += 249
        assertFalse(throttle.due())
    }

    @Test
    fun `a skipped ask does not push the next one back`() {
        throttle.due()
        now += 200
        throttle.due()
        now += 60
        assertTrue(throttle.due())
    }
}
