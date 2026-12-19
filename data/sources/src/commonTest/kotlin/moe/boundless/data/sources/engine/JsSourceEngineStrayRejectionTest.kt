package moe.boundless.data.sources.engine

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What the engine does when QuickJS reports a failed start of a call: a stray unhandled rejection, a runaway or a real throw. */
@OptIn(ExperimentalCoroutinesApi::class)
class JsSourceEngineStrayRejectionTest {
    @Test
    fun `an invoke that fails before its method got started is a source failure that says it threw synchronously`() =
        runTest {
            val h = EngineHarness(this)
            val engine = h.loadOk()
            h.js.failInvoke = AppError.Source("The script ran too long and was stopped.")

            val result = engine.call("getChapters", emptyList())

            assertEquals(
                AppError.Source("Ext Source failed: The script ran too long and was stopped."),
                assertIs<Outcome.Failure>(result).error,
            )
            assertTrue(
                h.log.entries.any {
                    it.message ==
                        "Extension \"ext\".getChapters threw synchronously: The script ran too long and was stopped."
                },
            )
        }

    @Test
    fun `an invoke that fails after its method started leaves the call running and its result is kept`() =
        runTest {
            val h = EngineHarness(this)
            h.js.failInvoke = AppError.Source("Error: an unhandled rejection")
            h.js.onInvoke = {
                h.js.entered += it.callId
                h.js.returned(it.callId, "\"fine\"")
            }
            val engine = h.loadOk()

            assertEquals(Outcome.Success(JsonPrimitive("fine")), engine.call("getChapters", emptyList()))
            assertEquals(emptyList(), h.log.entries)
        }

    @Test
    fun `an invoke that fails after its method started still waits for the settle`() =
        runTest {
            val h = EngineHarness(this)
            h.js.failInvoke = AppError.Source("Error: an unhandled rejection")
            h.js.onInvoke = { h.js.entered += it.callId }
            val engine = h.loadOk()

            val result = engine.call("getChapters", emptyList())

            assertEquals(Outcome.Failure(AppError.Network("Ext Source did not answer in time.")), result)
        }

    @Test
    fun `an invoke that fails while the call finishes in the meantime keeps the result`() =
        runTest {
            val h = EngineHarness(this)
            h.js.failInvoke = AppError.Source("Error: stray")
            h.js.onEntered = { h.js.returned(it, "5") }
            val engine = h.loadOk()

            val result = engine.call("getChapters", emptyList())

            assertEquals(Outcome.Success(JsonPrimitive(5)), result)
            assertEquals(emptyList(), h.log.entries)
        }

    @Test
    fun `an invoke that the runtime stopped as a runaway fails the call without asking whether it started`() =
        runTest {
            val h = EngineHarness(this)
            h.js.failInvoke = AppError.Source("The script ran too long and was stopped.")
            h.js.entered += 1
            val engine = h.loadOk()

            val result = engine.call("getChapters", emptyList())

            assertEquals(
                AppError.Source("Ext Source failed: The script ran too long and was stopped."),
                assertIs<Outcome.Failure>(result).error,
            )
            assertEquals(0, h.js.scripts.count { it.startsWith("__entered[") })
        }

    @Test
    fun `a stop reported as the bare word interrupted reads like the runtime sentence`() =
        runTest {
            val h = EngineHarness(this)
            h.js.onInvoke = { h.js.threw(it.callId, "interrupted") }
            val engine = h.loadOk()

            val result = engine.call("getChapters", emptyList())

            assertEquals(
                AppError.Source("Ext Source failed: The script ran too long and was stopped."),
                assertIs<Outcome.Failure>(result).error,
            )
            assertTrue(
                h.log.entries
                    .single()
                    .message
                    .endsWith("failed: interrupted"),
            )
        }

    @Test
    fun `an invoke that fails after the call already settled does not ask whether it started`() =
        runTest {
            val h = EngineHarness(this)
            h.js.failInvoke = AppError.Source("Error: stray")
            h.js.onInvoke = { h.js.returned(it.callId, "1") }
            val engine = h.loadOk()

            engine.call("getChapters", emptyList())

            assertEquals(0, h.js.scripts.count { it.startsWith("__entered[") })
        }
}
