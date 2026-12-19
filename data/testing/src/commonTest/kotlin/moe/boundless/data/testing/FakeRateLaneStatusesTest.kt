package moe.boundless.data.testing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class FakeRateLaneStatusesTest {
    private val now = Instant.fromEpochMilliseconds(1_000_000)

    @Test
    fun `a source nobody set reports an idle lane`() {
        val lane = FakeRateLaneStatuses().statusOf("a")

        assertFalse(lane.isPaced)
        assertEquals(0, lane.declaredInterval.inWholeMilliseconds)
        assertNull(lane.pausedUntil)
        assertEquals(0, lane.strikes)
    }

    @Test
    fun `a paced source reports its interval and no pause`() {
        val lanes = FakeRateLaneStatuses()

        lanes.pace("a", 500.milliseconds)

        assertTrue(lanes.statusOf("a").isPaced)
        assertEquals(500, lanes.statusOf("a").declaredInterval.inWholeMilliseconds)
        assertNull(lanes.statusOf("a").pausedUntil)
    }

    @Test
    fun `a pause is reported with its strikes and keeps the pace`() {
        val lanes = FakeRateLaneStatuses()
        lanes.pace("a", 500.milliseconds)

        lanes.pause("a", now + 30.seconds, strikes = 2)

        val lane = lanes.statusOf("a")
        assertEquals(now + 30.seconds, lane.pausedUntil)
        assertEquals(2, lane.strikes)
        assertTrue(lane.isPaced)
    }

    @Test
    fun `resuming ends the pause and forgets the strikes`() {
        val lanes = FakeRateLaneStatuses()
        lanes.pause("a", now + 30.seconds, strikes = 3)

        lanes.resume("a")

        assertNull(lanes.statusOf("a").pausedUntil)
        assertEquals(0, lanes.statusOf("a").strikes)
    }

    @Test
    fun `one source paused leaves the others idle`() {
        val lanes = FakeRateLaneStatuses()

        lanes.pause("a", now + 30.seconds)

        assertNull(lanes.statusOf("b").pausedUntil)
    }

    @Test
    fun `clearing a source makes it idle again`() {
        val lanes = FakeRateLaneStatuses()
        lanes.pace("a", 500.milliseconds)

        lanes.clear("a")

        assertFalse(lanes.statusOf("a").isPaced)
    }

    @Test
    fun `a request takes the next slot and the lane is free a gap later`() {
        val lanes = FakeRateLaneStatuses()
        lanes.pace("a", 500.milliseconds)

        assertEquals(0, lanes.reserve("a", now).inWholeMilliseconds)
        assertEquals(now + 500.milliseconds, lanes.statusOf("a").nextFreeAt)
        assertEquals(500, lanes.reserve("a", now).inWholeMilliseconds)
        assertEquals(now + 1000.milliseconds, lanes.statusOf("a").nextFreeAt)
        assertEquals(0, lanes.reserve("a", now + 5.seconds).inWholeMilliseconds)
    }

    @Test
    fun `a pause holds the slots and a pause keeps the slot taken`() {
        val lanes = FakeRateLaneStatuses()
        lanes.pace("a", 500.milliseconds)
        lanes.reserve("a", now)

        lanes.pause("a", now + 10.seconds)

        assertEquals(now + 500.milliseconds, lanes.statusOf("a").nextFreeAt)
        assertEquals(10_000, lanes.reserve("a", now).inWholeMilliseconds)
    }

    @Test
    fun `a source that declared no pace never waits and has no free moment`() {
        val lanes = FakeRateLaneStatuses()

        assertEquals(0, lanes.reserve("a", now).inWholeMilliseconds)
        assertNull(lanes.statusOf("a").nextFreeAt)
    }

    @Test
    fun `resuming a source nobody set changes nothing`() {
        val lanes = FakeRateLaneStatuses()

        lanes.resume("a")

        assertFalse(lanes.statusOf("a").isPaced)
    }
}
