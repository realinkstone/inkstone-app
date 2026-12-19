package moe.boundless.data.sources.http

import kotlinx.coroutines.ExperimentalCoroutinesApi
import moe.boundless.core.testing.FakeClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultRateLaneTest {
    private val clock = FakeClock(Instant.parse("2026-09-27T12:00:00Z"))
    private val lane = DefaultRateLane(clock)

    private fun rfc1123(at: Instant): String {
        val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        val date = at.toString() // 2026-09-27T12:00:07Z
        val weekday = days[((at.epochSeconds / 86_400 + 3) % 7).toInt()]
        val month = months[date.substring(5, 7).toInt() - 1]
        return "$weekday, ${date.substring(8, 10)} $month ${date.substring(0, 4)} ${date.substring(11, 19)} GMT"
    }

    @Test
    fun `the stricter of per second and per minute wins`() {
        lane.configure(requestsPerSecond = 2.0, requestsPerMinute = 60.0)

        assertEquals(1000.milliseconds, lane.declaredInterval)
    }

    @Test
    fun `a new limit replaces the old one instead of being merged with it`() {
        lane.configure(requestsPerSecond = 2.0, requestsPerMinute = 60.0)
        lane.configure(requestsPerSecond = 4.0, requestsPerMinute = null)

        assertEquals(250.milliseconds, lane.declaredInterval)
    }

    @Test
    fun `a source that lowers its limit takes effect on its next load`() {
        lane.configure(requestsPerSecond = 10.0, requestsPerMinute = null)
        lane.configure(requestsPerSecond = 1.0, requestsPerMinute = null)

        assertEquals(1000.milliseconds, lane.declaredInterval)
    }

    @Test
    fun `a limit with no positive number changes nothing`() {
        lane.configure(requestsPerSecond = 2.0, requestsPerMinute = null)

        lane.configure(requestsPerSecond = null, requestsPerMinute = null)
        lane.configure(requestsPerSecond = 0.0, requestsPerMinute = 0.0)
        lane.configure(requestsPerSecond = -3.0, requestsPerMinute = null)
        lane.configure(requestsPerSecond = Double.NaN, requestsPerMinute = null)

        assertEquals(500.milliseconds, lane.declaredInterval)
    }

    @Test
    fun `a limit is rounded up to a whole millisecond`() {
        lane.configure(requestsPerSecond = 3.0, requestsPerMinute = null)

        assertEquals(334.milliseconds, lane.declaredInterval)
    }

    @Test
    fun `a lane with no limit is not paced`() {
        assertFalse(lane.isPaced)
        assertEquals(Duration.ZERO, lane.declaredInterval)
    }

    @Test
    fun `a lane with a limit is paced`() {
        lane.configure(requestsPerSecond = 5.0, requestsPerMinute = null)

        assertTrue(lane.isPaced)
    }

    @Test
    fun `back to back reservations are spaced by the interval`() {
        lane.configure(requestsPerSecond = 2.0, requestsPerMinute = null)

        assertEquals(Duration.ZERO, lane.reserve())
        assertEquals(500.milliseconds, lane.reserve())
        assertEquals(1000.milliseconds, lane.reserve())
    }

    @Test
    fun `a reservation after the gap has passed waits for nothing`() {
        lane.configure(requestsPerSecond = 2.0, requestsPerMinute = null)
        lane.reserve()

        clock.advance(600.milliseconds)

        assertEquals(Duration.ZERO, lane.reserve())
    }

    @Test
    fun `a lane with no limit never makes anyone wait`() {
        repeat(5) { assertEquals(Duration.ZERO, lane.reserve()) }
    }

    @Test
    fun `Retry-After in seconds pauses the lane`() {
        assertEquals(10.seconds, lane.backOff("10"))
        assertEquals(10.seconds, lane.reserve())
    }

    @Test
    fun `Retry-After as a date pauses the lane until then`() {
        clock.advance(20.seconds)

        val pause = lane.backOff(rfc1123(clock.now() + 7.seconds))

        assertEquals(7.seconds, pause)
    }

    @Test
    fun `a Retry-After date in the past is no wait`() {
        assertEquals(Duration.ZERO, lane.backOff(rfc1123(clock.now() - 30.seconds)))
        assertEquals(1, lane.strikes)
    }

    @Test
    fun `a Retry-After with spaces around it is read`() {
        assertEquals(5.seconds, lane.backOff("  5 "))
    }

    @Test
    fun `a negative Retry-After is no wait`() {
        assertEquals(Duration.ZERO, lane.backOff("-5"))
    }

    @Test
    fun `a Retry-After that is neither a number nor a date falls back to the ladder`() {
        assertEquals(2.seconds, lane.backOff("soon"))
    }

    @Test
    fun `without Retry-After the pause doubles then caps`() {
        val pauses = List(6) { lane.backOff(null).inWholeSeconds }

        assertEquals(listOf(2L, 4L, 8L, 16L, 30L, 30L), pauses)
    }

    @Test
    fun `an answer that was not a throttle starts the ladder again`() {
        repeat(3) { lane.backOff(null) }

        lane.recovered()

        assertEquals(0, lane.strikes)
        assertEquals(2, lane.backOff(null).inWholeSeconds)
    }

    @Test
    fun `a huge Retry-After is capped at 60 seconds`() {
        assertEquals(60.seconds, lane.backOff("3600"))
    }

    @Test
    fun `a Retry-After beyond any number is capped too`() {
        assertEquals(60.seconds, lane.backOff("9999999999"))
    }

    @Test
    fun `a shorter pause never shortens one already in force`() {
        lane.backOff("30")
        lane.backOff("5")

        assertEquals(30.seconds, lane.reserve())
    }

    @Test
    fun `a longer pause extends the one in force`() {
        lane.backOff("5")
        lane.backOff("30")

        assertEquals(30.seconds, lane.reserve())
    }

    @Test
    fun `a pause holds back the paced slots too`() {
        lane.configure(requestsPerSecond = 2.0, requestsPerMinute = null)
        lane.backOff("10")

        assertEquals(10.seconds, lane.reserve())
        assertEquals(10.seconds + 500.milliseconds, lane.reserve())
    }

    @Test
    fun `strikes count the throttle replies in a row`() {
        lane.backOff(null)
        lane.backOff("1")

        assertEquals(2, lane.strikes)
    }

    @Test
    fun `the pause shows as paused until it passes`() {
        assertNull(lane.pausedUntil)

        lane.backOff("10")

        assertEquals(clock.now() + 10.seconds, lane.pausedUntil)
        clock.advance(10.seconds)
        assertNull(lane.pausedUntil)
    }

    @Test
    fun `a minute limit is spaced across the minute`() {
        lane.configure(requestsPerSecond = null, requestsPerMinute = 30.0)

        assertEquals(2.seconds, lane.declaredInterval)
        assertEquals(0.minutes, Duration.ZERO + lane.reserve())
    }

    @Test
    fun `a lane nobody used can serve a request now`() {
        lane.configure(requestsPerSecond = 2.0, requestsPerMinute = null)

        assertNull(lane.nextFreeAt)
    }

    @Test
    fun `a reserved slot makes the next one free a gap later and it frees up as time passes`() {
        lane.configure(requestsPerSecond = 2.0, requestsPerMinute = null)
        lane.reserve()

        assertEquals(clock.now() + 500.milliseconds, lane.nextFreeAt)
        clock.advance(300.milliseconds)
        assertEquals(clock.now() + 200.milliseconds, lane.nextFreeAt)
        clock.advance(200.milliseconds)
        assertNull(lane.nextFreeAt)
    }

    @Test
    fun `slots reserved back to back push the free moment out by a gap each`() {
        lane.configure(requestsPerSecond = 2.0, requestsPerMinute = null)
        repeat(3) { lane.reserve() }

        assertEquals(clock.now() + 1500.milliseconds, lane.nextFreeAt)
    }

    @Test
    fun `a pause is when the lane is free again`() {
        lane.configure(requestsPerSecond = 2.0, requestsPerMinute = null)
        lane.backOff("10")

        assertEquals(clock.now() + 10.seconds, lane.nextFreeAt)
    }

    @Test
    fun `a lane with no limit is free whatever was reserved`() {
        repeat(5) { lane.reserve() }

        assertNull(lane.nextFreeAt)
    }
}
