package moe.boundless.data.sources.engine

import moe.boundless.core.common.LogLevel
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** The Error Log line that says where a slow call's time went. */
class SlowCallsTest {
    private val clock = FakeClock()
    private val log = InMemoryErrorLog()
    private val slow = SlowCalls("novelfire", log, clock)

    @Test
    fun `a call under the limit says nothing`() {
        slow.report("getChapters", 14.seconds, Waits(requests = 3, networkMillis = 900), answered = true)

        assertTrue(log.entries.isEmpty())
    }

    @Test
    fun `a slow call is one warning of its source that says where the time went`() {
        val spent = Waits(requests = 8, throttled = 2, networkMillis = 1_300, laneMillis = 18_000, scriptMillis = 400)

        slow.report("getChapters", 22.seconds, spent, answered = true)

        val entry = log.entries.single()
        assertEquals(LogLevel.Warning, entry.level)
        assertEquals("novelfire", entry.source)
        assertEquals(
            "A slow source call: getChapters took 22.0 s. Spent on the network 1.3 s over 8 requests, 2 throttled; " +
                "its own pace and the pauses after throttle replies 18.0 s.",
            entry.message,
        )
    }

    @Test
    fun `every part that took half a second or more is named and the others are left out`() {
        val spent = Waits(requests = 1, networkMillis = 200, laneMillis = 499, gateMillis = 500, checkMillis = 12_000, scriptMillis = 2_049)

        val text = SlowCalls.describe("search", 16.seconds, spent, answered = true)

        assertEquals(
            "A slow source call: search took 16.0 s. Spent on the network 0.2 s over 1 requests; " +
                "waiting for a free connection to the site 0.5 s; security checks 12.0 s; the script 2.0 s.",
            text,
        )
    }

    @Test
    fun `a call that gave no answer says so`() {
        val text = SlowCalls.describe("getChapters", 270.seconds, Waits(checkMillis = 240_000), answered = false)

        assertEquals("A slow source call: getChapters gave no answer after 270.0 s. Spent on security checks 240.0 s.", text)
    }

    @Test
    fun `a call that asked the app for nothing slow says that too`() {
        val text = SlowCalls.describe("details", 20.seconds, Waits(), answered = true)

        assertEquals("A slow source call: details took 20.0 s. Nothing it asked of the app took long.", text)
    }

    @Test
    fun `a source that is slow on every call is reported once a minute`() {
        slow.report("a", 20.seconds, Waits(), answered = true)
        clock.advance(59.seconds)
        slow.report("b", 20.seconds, Waits(), answered = true)
        clock.advance(2.seconds)
        slow.report("c", 20.seconds, Waits(), answered = true)

        assertEquals(listOf("a", "c"), log.entries.map { it.message.substringAfter("call: ").substringBefore(" ") })
    }

    @Test
    fun `seconds read with one decimal and round to the nearest tenth`() {
        assertEquals("0.0 s", SlowCalls.seconds(0))
        assertEquals("0.1 s", SlowCalls.seconds(50))
        assertEquals("0.0 s", SlowCalls.seconds(49))
        assertEquals("12.3 s", SlowCalls.seconds(12_340))
        assertEquals("270.0 s", SlowCalls.seconds(270.seconds.inWholeMilliseconds))
        assertEquals("1.0 s", SlowCalls.seconds(950 + 49.milliseconds.inWholeMilliseconds))
    }

    @Test
    fun `a minute after the last report the source is reported again`() {
        slow.report("a", 20.seconds, Waits(), answered = true)
        clock.advance(1.minutes)
        slow.report("b", 20.seconds, Waits(), answered = true)

        assertEquals(2, log.entries.size)
    }
}
