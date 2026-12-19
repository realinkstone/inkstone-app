package moe.boundless.data.sources.engine

import moe.boundless.core.testing.FakeClock
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class ConsoleLogGateTest {
    @Test
    fun `the first lines of a window pass up to the limit`() {
        val gate = ConsoleLogGate(FakeClock(), limit = 3)

        assertTrue(gate.tryTake())
        assertTrue(gate.tryTake())
        assertTrue(gate.tryTake())
        assertFalse(gate.tryTake())
    }

    @Test
    fun `the default limit is fifty a minute`() {
        val gate = ConsoleLogGate(FakeClock())

        repeat(50) { assertTrue(gate.tryTake()) }
        assertFalse(gate.tryTake())
    }

    @Test
    fun `the window is fixed and starts with its first line`() {
        val clock = FakeClock()
        val gate = ConsoleLogGate(clock, limit = 1)
        assertTrue(gate.tryTake())

        clock.advance(59.seconds + 999.milliseconds)
        assertFalse(gate.tryTake())
        clock.advance(1.milliseconds)
        assertTrue(gate.tryTake())
    }

    @Test
    fun `a quiet minute starts a fresh window at the next line`() {
        val clock = FakeClock()
        val gate = ConsoleLogGate(clock, limit = 2)
        assertTrue(gate.tryTake())
        assertTrue(gate.tryTake())

        clock.advance(10.minutes)

        assertTrue(gate.tryTake())
        assertTrue(gate.tryTake())
        assertFalse(gate.tryTake())
    }
}
