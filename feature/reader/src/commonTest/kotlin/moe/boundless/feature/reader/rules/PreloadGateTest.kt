package moe.boundless.feature.reader.rules

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.model.reader.NetworkGate
import moe.boundless.feature.reader.platform.NetworkClassSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The cases of `preload_gate_test` over virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class PreloadGateTest {
    private class FakeNetwork(
        override var current: NetworkClass = NetworkClass.Wifi,
    ) : NetworkClassSource {
        val events = MutableSharedFlow<NetworkClass>(extraBufferCapacity = 8)
        override val changes: Flow<NetworkClass> = events
        var refreshes = 0

        override suspend fun refresh(): NetworkClass {
            refreshes++
            return current
        }

        fun change(to: NetworkClass) {
            current = to
            events.tryEmit(to)
        }
    }

    private fun TestScope.gate(
        network: FakeNetwork,
        inFlight: Int = 2,
        timeout: Long = 45_000,
    ) = PreloadGate(backgroundScope, network, { inFlight }, timeout)

    @Test
    fun `always allows and never refuses whatever the connection`() =
        runTest {
            val gate = gate(FakeNetwork(NetworkClass.Cellular))

            assertTrue(gate.allows(NetworkGate.Always))
            assertFalse(gate.allows(NetworkGate.Never))
        }

    @Test
    fun `wifi only refuses only a known cellular link`() =
        runTest {
            val network = FakeNetwork(NetworkClass.Cellular)
            val gate = gate(network)

            assertFalse(gate.allows(NetworkGate.WifiOnly))
            for (other in listOf(NetworkClass.Wifi, NetworkClass.Ethernet, NetworkClass.Other, NetworkClass.None)) {
                network.current = other
                assertTrue(gate.allows(NetworkGate.WifiOnly), other.toString())
            }
        }

    @Test
    fun `a change event flips the answer after start`() =
        runTest {
            val network = FakeNetwork(NetworkClass.Wifi)
            val gate = gate(network)
            gate.start()
            runCurrent()

            network.change(NetworkClass.Cellular)
            runCurrent()

            assertFalse(gate.allows(NetworkGate.WifiOnly))
            assertEquals(1, network.refreshes)
        }

    @Test
    fun `start twice reads the connection once`() =
        runTest {
            val network = FakeNetwork()
            val gate = gate(network)
            gate.start()
            gate.start()
            runCurrent()

            assertEquals(1, network.refreshes)
        }

    @Test
    fun `never and wifi only on cellular issue no warm calls`() =
        runTest {
            var calls = 0
            val never = gate(FakeNetwork())
            never.warm(NetworkGate.Never, "a") { calls++ }
            val cellular = gate(FakeNetwork(NetworkClass.Cellular))
            cellular.warm(NetworkGate.WifiOnly, "b") { calls++ }
            runCurrent()

            assertEquals(0, calls)
        }

    @Test
    fun `always runs every job`() =
        runTest {
            val ran = mutableListOf<String>()
            val gate = gate(FakeNetwork(), inFlight = 4)
            for (key in listOf("a", "b", "c")) gate.warm(NetworkGate.Always, key) { ran += key }
            runCurrent()

            assertEquals(listOf("a", "b", "c"), ran)
        }

    @Test
    fun `jobs in flight are capped and the rest run as slots free`() =
        runTest {
            val gates = (1..4).associateWith { CompletableDeferred<Unit>() }
            val started = mutableListOf<Int>()
            val gate = gate(FakeNetwork(), inFlight = 2)
            for (i in 1..4) {
                gate.warm(NetworkGate.Always, "k$i") {
                    started += i
                    gates.getValue(i).await()
                }
            }
            runCurrent()

            assertEquals(listOf(1, 2), started)
            assertEquals(2, gate.inFlight)
            assertEquals(2, gate.queued)

            gates.getValue(1).complete(Unit)
            runCurrent()
            assertEquals(listOf(1, 2, 3), started)

            gates.getValue(2).complete(Unit)
            gates.getValue(3).complete(Unit)
            gates.getValue(4).complete(Unit)
            runCurrent()
            assertEquals(listOf(1, 2, 3, 4), started)
            assertEquals(0, gate.inFlight)
        }

    @Test
    fun `a key already queued or running is ignored`() =
        runTest {
            val hold = CompletableDeferred<Unit>()
            var runs = 0
            val gate = gate(FakeNetwork(), inFlight = 1)
            gate.warm(NetworkGate.Always, "same") {
                runs++
                hold.await()
            }
            gate.warm(NetworkGate.Always, "same") { runs++ }
            runCurrent()
            gate.warm(NetworkGate.Always, "same") { runs++ }
            hold.complete(Unit)
            runCurrent()

            assertEquals(1, runs)
            gate.warm(NetworkGate.Always, "same") { runs++ }
            runCurrent()
            assertEquals(2, runs)
        }

    @Test
    fun `a queued job is dropped when the connection stops allowing it`() =
        runTest {
            val network = FakeNetwork(NetworkClass.Wifi)
            val hold = CompletableDeferred<Unit>()
            val ran = mutableListOf<String>()
            val gate = gate(network, inFlight = 1)
            gate.start()
            runCurrent()
            gate.warm(NetworkGate.WifiOnly, "first") {
                hold.await()
                ran += "first"
            }
            gate.warm(NetworkGate.WifiOnly, "second") { ran += "second" }
            runCurrent()

            network.change(NetworkClass.Cellular)
            runCurrent()
            hold.complete(Unit)
            runCurrent()

            assertEquals(listOf("first"), ran)
            assertEquals(0, gate.queued)
        }

    @Test
    fun `a failing job frees its slot`() =
        runTest {
            val ran = mutableListOf<String>()
            val gate = gate(FakeNetwork(), inFlight = 1)
            gate.warm(NetworkGate.Always, "bad") { error("boom") }
            gate.warm(NetworkGate.Always, "good") { ran += "good" }
            runCurrent()

            assertEquals(listOf("good"), ran)
        }

    @Test
    fun `a stuck job frees its slot after the timeout`() =
        runTest {
            val ran = mutableListOf<String>()
            val gate = gate(FakeNetwork(), inFlight = 1, timeout = 45_000)
            gate.warm(NetworkGate.Always, "stuck") { CompletableDeferred<Unit>().await() }
            gate.warm(NetworkGate.Always, "next") { ran += "next" }
            runCurrent()
            assertEquals(emptyList(), ran)

            advanceTimeBy(45_001)
            runCurrent()

            assertEquals(listOf("next"), ran)
        }

    @Test
    fun `clear queued forgets jobs that have not started`() =
        runTest {
            val hold = CompletableDeferred<Unit>()
            val ran = mutableListOf<String>()
            val gate = gate(FakeNetwork(), inFlight = 1)
            gate.warm(NetworkGate.Always, "running") {
                hold.await()
                ran += "running"
            }
            gate.warm(NetworkGate.Always, "waiting") { ran += "waiting" }
            runCurrent()

            gate.clearQueued()
            hold.complete(Unit)
            runCurrent()

            assertEquals(listOf("running"), ran)
            gate.warm(NetworkGate.Always, "waiting") { ran += "again" }
            runCurrent()
            assertEquals(listOf("running", "again"), ran)
        }
}
