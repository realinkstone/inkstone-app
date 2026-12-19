package moe.boundless.kmp.reader.platform

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import moe.boundless.feature.reader.rules.BatteryReading
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BatteryReaderTest {
    private class ScriptedSource(
        private val script: MutableList<() -> BatteryReading?>,
        private val events: () -> Flow<Unit> = { flowOf() },
    ) : BatterySource {
        var reads = 0

        override fun read(): BatteryReading? {
            reads++
            return script.removeAt(0)()
        }

        override fun changes(): Flow<Unit> = events()
    }

    private val good = BatteryReading(80, charging = true)
    private var now = 0L

    private fun reader(
        vararg script: () -> BatteryReading?,
        events: () -> Flow<Unit> = { flowOf() },
    ): Pair<BatteryReader, ScriptedSource> {
        val source = ScriptedSource(script.toMutableList(), events)
        return BatteryReader(source) { now } to source
    }

    private val miss: () -> BatteryReading? = { null }
    private val boom: () -> BatteryReading? = { error("no battery service") }

    @Test
    fun `a good reading passes through`() {
        val (reader, _) = reader({ good })

        assertEquals(good, reader.read())
    }

    @Test
    fun `one null reading is transient and a later good one recovers`() {
        val (reader, _) = reader(miss, { good })

        assertNull(reader.read())
        assertFalse(reader.unavailable)
        assertEquals(good, reader.read())
    }

    @Test
    fun `a thrown read is transient too`() {
        val (reader, _) = reader(boom, { good })

        assertNull(reader.read())
        assertEquals(good, reader.read())
    }

    @Test
    fun `a good reading resets the failure count`() {
        val (reader, _) = reader(miss, miss, { good }, miss, miss, { good })

        reader.read()
        reader.read()
        reader.read()
        reader.read()
        reader.read()

        assertFalse(reader.unavailable)
        assertEquals(good, reader.read())
    }

    @Test
    fun `three misses in a row give up`() {
        val (reader, _) = reader(miss, miss, miss)

        repeat(3) { assertNull(reader.read()) }

        assertTrue(reader.unavailable)
    }

    @Test
    fun `three thrown reads give up as well`() {
        val (reader, _) = reader(boom, boom, boom)

        repeat(3) { reader.read() }

        assertTrue(reader.unavailable)
    }

    @Test
    fun `after giving up it stays quiet until the probe time`() {
        val (reader, source) = reader(miss, miss, miss)
        repeat(3) { reader.read() }

        now = BATTERY_PROBE_MILLIS - 1

        assertNull(reader.read())
        assertEquals(3, source.reads)
    }

    @Test
    fun `one probe after that recovers a battery that appears`() {
        val (reader, source) = reader(miss, miss, miss, { good })
        repeat(3) { reader.read() }

        now = BATTERY_PROBE_MILLIS

        assertEquals(good, reader.read())
        assertFalse(reader.unavailable)
        assertEquals(4, source.reads)
    }

    @Test
    fun `a failed probe waits a full interval again`() {
        val (reader, source) = reader(miss, miss, miss, miss, { good })
        repeat(3) { reader.read() }
        now = BATTERY_PROBE_MILLIS
        assertNull(reader.read())

        now = BATTERY_PROBE_MILLIS * 2 - 1
        assertNull(reader.read())
        assertEquals(4, source.reads)

        now = BATTERY_PROBE_MILLIS * 2
        assertEquals(good, reader.read())
    }

    @Test
    fun `charging changes are forwarded`() =
        runTest {
            val (reader, _) = reader(events = { flowOf(Unit, Unit) })

            assertEquals(listOf(Unit, Unit), reader.changes.toList())
        }

    @Test
    fun `a stream that throws on creation reads as empty`() =
        runTest {
            val (reader, _) = reader(events = { error("no receiver") })

            assertTrue(reader.changes.toList().isEmpty())
        }

    @Test
    fun `a stream error is swallowed`() =
        runTest {
            val (reader, _) = reader(events = { flow { error("receiver died") } })

            assertTrue(reader.changes.toList().isEmpty())
        }

    private companion object {
        const val BATTERY_PROBE_MILLIS = 10 * 60 * 1000L
    }
}
