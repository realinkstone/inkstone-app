package moe.boundless.data.sources.engine.host

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.data.sources.engine.HostChannels
import moe.boundless.data.sources.engine.obj
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The set of handlers an engine gets. */
class DefaultHostHandlersTest {
    @Test
    fun `every channel that reaches outside the script has exactly one handler`() {
        val channels = defaultHostHandlers().map { it.channel }

        val expected =
            setOf(
                HostChannels.REQUEST,
                HostChannels.RATE_LIMIT,
                HostChannels.STATE_STORE,
                HostChannels.STATE_RETRIEVE,
                HostChannels.DESCRAMBLE,
                HostChannels.VERIFY,
                HostChannels.WEB_VIEW,
            )
        assertEquals(expected, channels.toSet())
        assertEquals(expected.size, channels.size)
    }

    @Test
    fun `no handler takes a channel the engine handles itself`() {
        val channels = defaultHostHandlers().map { it.channel }

        for (own in listOf(HostChannels.SETTLE, HostChannels.CONSOLE, HostChannels.TIMER)) assertFalse(own in channels)
    }

    @Test
    fun `one list serves several engines because the handlers keep no state`() =
        runTest {
            val handlers = defaultHostHandlers().associateBy { it.channel }
            val a = HandlerHarness(sourceId = "a")
            val b = HandlerHarness(sourceId = "b")
            val store = obj("id" to JsonPrimitive(1), "key" to JsonPrimitive("k"), "value" to JsonPrimitive("from a"))
            val retrieve = obj("id" to JsonPrimitive(2), "key" to JsonPrimitive("k"))

            handlers.getValue(HostChannels.STATE_STORE).handle(store, a.context)

            assertEquals(JsonPrimitive("from a"), handlers.getValue(HostChannels.STATE_RETRIEVE).handle(retrieve, a.context).resolved())
            assertEquals(null, handlers.getValue(HostChannels.STATE_RETRIEVE).handle(retrieve, b.context).resolved())
        }
}
