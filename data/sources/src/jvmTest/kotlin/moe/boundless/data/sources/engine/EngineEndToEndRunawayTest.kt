package moe.boundless.data.sources.engine

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.js.JsRuntimeOptions
import moe.boundless.data.sources.fakes.FakeHostPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Stray rejections and runaway scripts, which QuickJS reports as failed evaluates, against what the engine does with them. */
class EngineEndToEndRunawayTest {
    private val allowedOnly = FakeHostPolicy { _, host -> if (host == "allowed.example") HostAccess.Allowed else HostAccess.HostNotAllowed }
    private val quick = JsRuntimeOptions(evaluationTimeoutMillis = 300)
    private val request = "{ url: 'https://allowed.example/' }"

    private val source =
        EngineSources.withMethods(
            """
            async ping(n) { return n + 1; }
            async stray() { Promise.reject(new Error('stray')); return 'fine'; }
            async strayThenAwait() {
              App.createRequestManager().schedule();
              await App.createRequestManager().schedule($request);
              return 'ok';
            }
            async refusedFireAndForget() {
              App.createRequestManager().schedule({ url: 'https://blocked.example/' });
              await App.createRequestManager().schedule($request);
              return 'ok';
            }
            async spinNow() { while (true) {} }
            async spinLater() { await App.createRequestManager().schedule($request); while (true) {} }
            async spinInTimer() { setTimeout(function () { while (true) {} }, 10); await new Promise(function () {}); }
            """.trimIndent(),
        )

    private suspend fun SourceEngine.run(method: String): Outcome<JsonElement?> = call(method, listOf(JsonObject(emptyMap())))

    private fun value(result: Outcome<JsonElement?>): JsonElement? =
        assertIs<Outcome.Success<JsonElement?>>(result, result.toString()).value

    @Test
    fun `a method that leaves an unhandled rejection behind still returns its result`() =
        realTime {
            val h = RealEngineHarness(policy = allowedOnly)
            val engine = h.loadOk(source)

            assertEquals(JsonPrimitive("fine"), value(engine.run("stray")))
        }

    @Test
    fun `an unhandled rejection during the start of a call does not end the call`() =
        realTime {
            val h = RealEngineHarness(policy = allowedOnly)
            val engine = h.loadOk(source)

            assertEquals(JsonPrimitive("ok"), value(engine.run("strayThenAwait")))
        }

    @Test
    fun `a fire and forget request that is refused does not fail the call`() =
        realTime {
            val h = RealEngineHarness(policy = allowedOnly)
            val engine = h.loadOk(source)

            assertEquals(JsonPrimitive("ok"), value(engine.run("refusedFireAndForget")))
        }

    @Test
    fun `a script stopped in the start of a call fails that call at once and the engine goes on`() =
        realTime {
            val h = RealEngineHarness(policy = allowedOnly, runtimeOptions = quick)
            val engine = h.loadOk(source)

            val error = assertIs<Outcome.Failure>(engine.run("spinNow")).error

            assertEquals(AppError.Source("Test Source failed: The script ran too long and was stopped."), error)
            assertEquals(JsonPrimitive(3), value(engine.call("ping", listOf(JsonPrimitive(2)))))
        }

    @Test
    fun `a script stopped while it continues after a reply fails the call at once`() =
        realTime {
            val h = RealEngineHarness(policy = allowedOnly, runtimeOptions = quick)
            val engine = h.loadOk(source)

            val error = assertIs<Outcome.Failure>(engine.run("spinLater")).error

            assertEquals(AppError.Source("Test Source failed: The script ran too long and was stopped."), error)
            assertEquals(JsonPrimitive(3), value(engine.call("ping", listOf(JsonPrimitive(2)))))
        }

    @Test
    fun `a script stopped inside a timer fails the calls in flight`() =
        realTime {
            val h = RealEngineHarness(policy = allowedOnly, runtimeOptions = quick)
            val engine = h.loadOk(source)

            val error = assertIs<Outcome.Failure>(engine.run("spinInTimer")).error

            assertTrue(error is AppError.Source && "too long" in error.message, error.toString())
        }
}
