package moe.boundless.data.sources.engine

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals

/** A runaway script that QuickJS stopped while it continued a reply or a timer fails the calls in flight at once. */
@OptIn(ExperimentalCoroutinesApi::class)
class JsSourceEngineRunawayTest {
    @Test
    fun `a reply that continues a runaway script fails the calls in flight at once`() =
        runTest {
            val handler = LambdaHandler(HostChannels.REQUEST) { _, _ -> HostReply.Resolve(JsonPrimitive(1)) }
            val js =
                ScriptedJs(
                    failWhen = { if (it.startsWith("__settle(")) AppError.Source("The script ran too long and was stopped.") else null },
                )
            val h = EngineHarness(this, js = js, handlers = listOf(handler))
            h.js.onInvoke = { h.js.send(HostChannels.REQUEST, request(1)) }
            val engine = h.loadOk()

            val result = engine.call("getSearchResults", emptyList())

            assertEquals(Outcome.Failure(AppError.Source("Ext Source failed: The script ran too long and was stopped.")), result)
            assertEquals(0, testScheduler.currentTime)
        }

    @Test
    fun `a reply that fails for another reason leaves the calls in flight waiting`() =
        runTest {
            val handler = LambdaHandler(HostChannels.REQUEST) { _, _ -> HostReply.Resolve(JsonPrimitive(1)) }
            val h = EngineHarness(this, js = ScriptedJs(failSettle = AppError.Source("Error: stray")), handlers = listOf(handler))
            h.js.onInvoke = { h.js.send(HostChannels.REQUEST, request(1)) }
            h.js.onSettle = { _, _ -> h.js.returned(1, "\"done\"") }
            val engine = h.loadOk()

            val result = engine.call("getSearchResults", emptyList())

            assertEquals(Outcome.Success(JsonPrimitive("done")), result)
        }

    @Test
    fun `a timer that continues a runaway script fails the calls in flight at once`() =
        runTest {
            val js = ScriptedJs(failWhen = { if (it.startsWith("__fire(")) AppError.Source("interrupted") else null })
            val h = EngineHarness(this, js = js)
            h.js.onInvoke = { h.js.send(HostChannels.TIMER, timer(1, 10)) }
            val engine = h.loadOk()

            val result = engine.call("getSearchResults", emptyList())

            assertEquals(Outcome.Failure(AppError.Source("Ext Source failed: The script ran too long and was stopped.")), result)
            assertEquals(10, testScheduler.currentTime)
        }
}
