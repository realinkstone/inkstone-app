package moe.boundless.data.sources.http

import moe.boundless.core.testing.FakeClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class RateLaneStatusTest {
    private val clock = FakeClock()
    private val lanes = DefaultRateLanes(clock)

    @Test
    fun `a source that never declared a limit reports an idle lane`() {
        val status = lanes.statusOf("quiet")

        assertFalse(status.isPaced)
        assertEquals(Duration.ZERO, status.declaredInterval)
        assertNull(status.pausedUntil)
        assertEquals(0, status.strikes)
    }

    @Test
    fun `the status is the lane the engine paces on`() {
        assertSame(lanes.forSource("paced"), lanes.statusOf("paced"))
    }

    @Test
    fun `the same source always gets the same lane`() {
        assertSame(lanes.forSource("a"), lanes.forSource("a"))
    }

    @Test
    fun `different sources get different lanes`() {
        assertNotSame(lanes.forSource("a"), lanes.forSource("b"))
    }

    @Test
    fun `a limit the engine configures shows in the status`() {
        lanes.forSource("paced").configure(requestsPerSecond = 4.0, requestsPerMinute = null)

        val status = lanes.statusOf("paced")

        assertEquals(true, status.isPaced)
        assertEquals(250.milliseconds, status.declaredInterval)
    }

    @Test
    fun `a throttle the engine hits shows as a pause and a strike`() {
        lanes.forSource("slow").backOff("10")

        val status = lanes.statusOf("slow")

        assertEquals(clock.now() + 10.seconds, status.pausedUntil)
        assertEquals(1, status.strikes)
    }

    @Test
    fun `the pause ends when its time passes and the strikes stay until an answer`() {
        lanes.forSource("slow").backOff("10")

        clock.advance(11.seconds)

        val status = lanes.statusOf("slow")
        assertNull(status.pausedUntil)
        assertEquals(1, status.strikes)
    }

    @Test
    fun `a good answer clears the strikes`() {
        val lane = lanes.forSource("slow")
        lane.backOff(null)
        lane.backOff(null)

        lane.recovered()

        assertEquals(0, lanes.statusOf("slow").strikes)
    }

    @Test
    fun `one source's throttle does not show on another`() {
        lanes.forSource("slow").backOff("30")

        val other = lanes.statusOf("other")

        assertNull(other.pausedUntil)
        assertEquals(0, other.strikes)
    }
}
