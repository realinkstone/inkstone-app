package moe.boundless.data.sources.engine

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/** The host half of setTimeout and clearTimeout, in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class JsSourceEngineTimersTest {
    @Test
    fun `a timer fires after its delay in virtual time`() =
        runTest {
            val h = EngineHarness(this)
            h.scriptSends(HostChannels.TIMER to timer(1, 1500))
            callOnce(h.loadOk())

            advanceTimeBy(1499)
            runCurrent()
            assertEquals(emptyList(), h.js.fired)
            advanceTimeBy(1)
            runCurrent()

            assertEquals(listOf(1L), h.js.fired)
        }

    @Test
    fun `a cleared timer never fires`() =
        runTest {
            val h = EngineHarness(this)
            h.scriptSends(
                HostChannels.TIMER to timer(1, 1000),
                HostChannels.TIMER to obj("id" to JsonPrimitive(1), "cancel" to JsonPrimitive(true)),
            )
            callOnce(h.loadOk())

            advanceTimeBy(5_000)
            runCurrent()

            assertEquals(emptyList(), h.js.fired)
        }

    @Test
    fun `a timer set while another fires is read by the pump that fired it`() =
        runTest {
            val h = EngineHarness(this)
            h.scriptSends(HostChannels.TIMER to timer(1, 10))
            h.js.onFire = { id -> if (id == 1L) h.js.send(HostChannels.TIMER, timer(2, 20)) }
            callOnce(h.loadOk())

            advanceTimeBy(31)
            runCurrent()

            assertEquals(listOf(1L, 2L), h.js.fired)
        }

    @Test
    fun `a negative or missing delay fires at once`() =
        runTest {
            val h = EngineHarness(this)
            h.scriptSends(HostChannels.TIMER to timer(1, -5), HostChannels.TIMER to obj("id" to JsonPrimitive(2)))

            callOnce(h.loadOk())

            assertEquals(listOf(1L, 2L), h.js.fired)
        }

    @Test
    fun `a timer message with no id is ignored`() =
        runTest {
            val h = EngineHarness(this)
            h.scriptSends(HostChannels.TIMER to obj("ms" to JsonPrimitive(0)))

            callOnce(h.loadOk())

            assertEquals(emptyList(), h.js.fired)
        }

    @Test
    fun `closing the engine ends every timer`() =
        runTest {
            val h = EngineHarness(this)
            h.scriptSends(HostChannels.TIMER to timer(1, 60_000))
            val engine = h.loadOk()
            callOnce(engine)

            engine.close()
            advanceTimeBy(120_000)
            runCurrent()

            assertEquals(emptyList(), h.js.fired)
        }
}
