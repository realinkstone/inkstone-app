package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** An engine nobody used for ten minutes is closed, by the next call or by the sweep; one with a call running never is. */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultSourceRuntimeIdleTest {
    @Test
    fun `the next call of any source closes an engine left idle for ten minutes`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            h.install("b")
            h.runtime.clientFor("a").value()
            advanceTimeBy(9.minutes)
            h.runtime.clientFor("b").value()
            assertTrue(h.runtime.isLoaded("a"))

            advanceTimeBy(2.minutes)
            h.runtime.clientFor("b").value()
            runCurrent()

            assertFalse(h.runtime.isLoaded("a"))
            assertTrue(
                h.loader
                    .enginesOf("a")
                    .single()
                    .closed,
            )
            assertTrue(h.runtime.isLoaded("b"))
        }

    @Test
    fun `a closed engine loads again on the next call of its client`() =
        runTest {
            val h = RuntimeHarness(this, ControlledLoader { _, _, _ -> resolved("[]") })
            h.install("a")
            h.install("b")
            val client = h.runtime.clientFor("a").value()
            advanceTimeBy(11.minutes)
            h.runtime.clientFor("b").value()
            assertFalse(h.runtime.isLoaded("a"))

            assertEquals(emptyList(), client.chapters("m").value())

            assertTrue(h.runtime.isLoaded("a"))
            assertEquals(2, h.loader.enginesOf("a").size)
        }

    @Test
    fun `the sweep closes idle engines without any call and stops when none is left`() =
        runTest {
            val h = RuntimeHarness(this, sweepEvery = 2.minutes)
            h.install("a")
            h.runtime.clientFor("a").value()

            advanceTimeBy(9.minutes)
            assertTrue(h.runtime.isLoaded("a"))
            advanceTimeBy(3.minutes)

            assertFalse(h.runtime.isLoaded("a"))
            assertTrue(
                h.loader
                    .enginesOf("a")
                    .single()
                    .closed,
            )
            advanceTimeBy(30.minutes)
        }

    @Test
    fun `an engine with a call running is not closed however long it takes`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val loader =
                ControlledLoader { _, _, _ ->
                    gate.await()
                    resolved("[]")
                }
            val h = RuntimeHarness(this, loader, sweepEvery = 2.minutes)
            h.install("a")
            val client = h.runtime.clientFor("a").value()
            val call = async { client.chapters("m") }
            runCurrent()

            advanceTimeBy(30.minutes)

            assertTrue(h.runtime.isLoaded("a"))
            gate.complete(Unit)
            assertEquals(emptyList(), call.await().value())
            // The sweep runs while any engine is loaded, so the test ends with none.
            h.runtime.invalidate("a")
        }

    @Test
    fun `a memory warning closes the engines idle for a minute and keeps the fresh ones`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            h.install("b")
            h.runtime.clientFor("a").value()
            advanceTimeBy(2.minutes)
            h.runtime.clientFor("b").value()

            h.runtime.trimMemory()

            assertFalse(h.runtime.isLoaded("a"))
            assertTrue(h.runtime.isLoaded("b"))
        }
}
