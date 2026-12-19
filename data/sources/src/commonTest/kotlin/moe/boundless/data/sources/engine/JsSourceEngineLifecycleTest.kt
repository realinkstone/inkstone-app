package moe.boundless.data.sources.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Closing and cancelling: the Dart dispose deferral and its safety tests, on a fake runtime. */
@OptIn(ExperimentalCoroutinesApi::class)
class JsSourceEngineLifecycleTest {
    @Test
    fun `closing an idle engine releases the runtime at once`() =
        runTest {
            val h = EngineHarness(this)
            val engine = h.loadOk()

            engine.close()

            assertTrue(h.runtime.isClosed)
        }

    @Test
    fun `closing twice is safe`() =
        runTest {
            val h = EngineHarness(this)
            val engine = h.loadOk()

            engine.close()
            engine.close()

            assertTrue(h.runtime.isClosed)
        }

    @Test
    fun `a call on a closed engine fails at once with not found and is logged`() =
        runTest {
            val h = EngineHarness(this)
            val engine = h.loadOk()
            engine.close()

            val result = engine.call("getSearchResults", emptyList())

            assertEquals(Outcome.Failure(AppError.NotFound("Ext Source is no longer available.")), result)
            assertEquals(emptyList(), h.js.invocations)
            assertTrue(h.log.entries.any { it.message == "Extension \"ext\" is no longer available." && it.level == LogLevel.Error })
        }

    @Test
    fun `hasMethod is false on a closed engine`() =
        runTest {
            val h = EngineHarness(this, js = ScriptedJs(methods = setOf("getSearchTags")))
            val engine = h.loadOk()
            engine.close()

            assertFalse(engine.hasMethod("getSearchTags"))
        }

    @Test
    fun `closing during a call keeps the runtime until the call finishes`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val asksHost =
                LambdaHandler(HostChannels.REQUEST) { _, _ ->
                    gate.await()
                    HostReply.Resolve(JsonPrimitive("done"))
                }
            val h = EngineHarness(this, handlers = listOf(asksHost))
            h.js.onInvoke = { h.js.send(HostChannels.REQUEST, obj("id" to JsonPrimitive(7))) }
            h.js.onSettle = { _, _ -> h.js.returned(1, "\"finished\"") }
            val engine = h.loadOk()

            val call = async { engine.call("getSearchResults", emptyList()) }
            runCurrent()
            engine.close()

            assertFalse(h.runtime.isClosed)
            assertEquals(
                Outcome.Failure(AppError.NotFound("Ext Source is no longer available.")),
                engine.call("getChapters", emptyList()),
            )

            gate.complete(Unit)
            assertEquals(Outcome.Success(JsonPrimitive("finished")), call.await())
            assertTrue(h.runtime.isClosed)
        }

    @Test
    fun `a call that fails still lets a pending close finish`() =
        runTest {
            val h = EngineHarness(this)
            val engine = h.loadOk()

            val call = async { engine.call("getSearchResults", emptyList()) }
            runCurrent()
            engine.close()
            assertFalse(h.runtime.isClosed)

            assertIs<Outcome.Failure>(call.await())
            assertTrue(h.runtime.isClosed)
        }

    @Test
    fun `a late reply after the engine is released finds a closed runtime and is dropped`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val slow =
                LambdaHandler(HostChannels.REQUEST) { _, _ ->
                    withContext(NonCancellable) { gate.await() }
                    HostReply.Resolve(JsonPrimitive("late"))
                }
            val h = EngineHarness(this, handlers = listOf(slow))
            h.js.onInvoke = {
                h.js.send(HostChannels.REQUEST, obj("id" to JsonPrimitive(3)))
                h.js.returned(it.callId, "null")
            }
            val engine = h.loadOk()
            engine.call("getSearchResults", emptyList())
            runCurrent()
            engine.close()
            val evaluatedBefore = h.runtime.evaluated.size

            gate.complete(Unit)
            runCurrent()

            assertTrue(h.runtime.isClosed)
            assertEquals(evaluatedBefore, h.runtime.evaluated.size)
            assertEquals(emptyList(), h.js.settles)
        }

    @Test
    fun `a late failure after the engine is released does not touch the runtime either`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val failing =
                LambdaHandler(HostChannels.REQUEST) { _, _ ->
                    withContext(NonCancellable) { gate.await() }
                    HostReply.Reject(HostErrorKind.Source, "connection lost")
                }
            val h = EngineHarness(this, handlers = listOf(failing))
            h.js.onInvoke = {
                h.js.send(HostChannels.REQUEST, obj("id" to JsonPrimitive(3)))
                h.js.returned(it.callId, "null")
            }
            val engine = h.loadOk()
            engine.call("getSearchResults", emptyList())
            runCurrent()
            engine.close()
            val evaluatedBefore = h.runtime.evaluated.size

            gate.complete(Unit)
            runCurrent()

            assertEquals(evaluatedBefore, h.runtime.evaluated.size)
        }

    @Test
    fun `cancelling a caller frees its slot so a close releases the runtime`() =
        runTest {
            val h = EngineHarness(this)
            val engine = h.loadOk()
            val call = launch { engine.call("getSearchResults", emptyList()) }
            runCurrent()

            call.cancelAndJoin()
            engine.close()

            assertTrue(h.runtime.isClosed)
        }

    @Test
    fun `a settle for a cancelled call is dropped and does not disturb the next call`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = { if (it.callId == 2L) h.js.returned(2, "\"second\"") }
            val engine = h.loadOk()
            val first = launch { engine.call("a", emptyList()) }
            runCurrent()
            first.cancelAndJoin()
            h.js.returned(1, "\"too late\"")

            val second = engine.call("b", emptyList())

            assertEquals(Outcome.Success(JsonPrimitive("second")), second)
        }

    @Test
    fun `a cancelled call leaves the script running and its requests are still answered`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val request =
                LambdaHandler(HostChannels.REQUEST) { _, _ ->
                    gate.await()
                    HostReply.Resolve(JsonPrimitive(1))
                }
            val h = EngineHarness(this, handlers = listOf(request))
            h.js.onInvoke = { h.js.send(HostChannels.REQUEST, obj("id" to JsonPrimitive(5))) }
            val engine = h.loadOk()
            val call = launch { engine.call("a", emptyList()) }
            runCurrent()

            call.cancelAndJoin()
            gate.complete(Unit)
            runCurrent()

            assertEquals(listOf("__settle(5, true, 1)"), h.js.settles)
        }
}
