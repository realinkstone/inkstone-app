package moe.boundless.data.sources.http

import kotlinx.coroutines.test.runTest
import moe.boundless.core.testing.FakeClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** A throttle reply from a site pauses every source's requests to it, not only the source that got it. */
class RateLanesOriginTest {
    private val clock = FakeClock()
    private val lanes = DefaultRateLanes(clock)
    private val origin = "https://site.example"

    private fun lane(id: String) = lanes.forSource(id) as DefaultRateLane

    @Test
    fun `an origin pause makes another source wait for the origin`() {
        lanes.backOffOrigin(origin, 10.seconds)

        assertEquals(10.seconds, lane("other").reserve(origin))
        assertEquals(Duration.ZERO, lane("elsewhere").reserve("https://another.example"))
    }

    @Test
    fun `a source that never called the origin shows no pause`() {
        lanes.backOffOrigin(origin, 10.seconds)

        assertNull(lanes.statusOf("quiet").pausedUntil)
        assertNull(lanes.statusOf("quiet").nextFreeAt)
    }

    @Test
    fun `the status of a source that calls the origin is the longer of its own pause and the origin pause`() {
        val other = lane("other")
        other.reserve(origin)
        lanes.backOffOrigin(origin, 10.seconds)

        assertEquals(clock.now() + 10.seconds, lanes.statusOf("other").pausedUntil)
        assertEquals(clock.now() + 10.seconds, lanes.statusOf("other").nextFreeAt)

        other.backOff("30")

        assertEquals(clock.now() + 30.seconds, lanes.statusOf("other").pausedUntil)
    }

    @Test
    fun `the pause is read for a scheduler and ends with time`() {
        lanes.backOffOrigin(origin, 10.seconds)

        assertEquals(clock.now() + 10.seconds, lanes.originPausedUntil(origin))
        assertNull(lanes.originPausedUntil("https://another.example"))

        clock.advance(11.seconds)

        assertNull(lanes.originPausedUntil(origin))
        assertNull(lane("other").also { it.reserve(origin) }.pausedUntil)
    }

    @Test
    fun `a shorter pause never shortens a longer one`() {
        lanes.backOffOrigin(origin, 30.seconds)
        lanes.backOffOrigin(origin, 5.seconds)

        assertEquals(clock.now() + 30.seconds, lanes.originPausedUntil(origin))
    }

    @Test
    fun `a source that was throttled keeps its own strikes and the others get none`() {
        lane("hit").backOff("10")
        lanes.backOffOrigin(origin, 10.seconds)

        assertEquals(1, lanes.statusOf("hit").strikes)
        assertEquals(0, lanes.statusOf("other").strikes)
    }
}
