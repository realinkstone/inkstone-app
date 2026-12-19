package moe.boundless.data.sources.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Dart `dispose` deferral and its two safety tests, on a real runtime. */
class EngineEndToEndCloseTest {
    private fun search(host: String) = listOf<JsonElement?>(JsonObject(mapOf("feed" to JsonPrimitive(host))), null)

    @Test
    fun `closing during a call keeps the runtime until the call finishes`() =
        realTime {
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val http =
                FakeSourceHttpClient {
                    started.complete(Unit)
                    gate.await()
                    FakeSourceHttpClient.ok("{}", status = 201)
                }
            val h = RealEngineHarness(http = http)
            val engine = h.loadOk(EngineSources.statusProbe)
            val runtime = h.runtimes.runtimes.single()

            val inFlight = async { engine.call("getSearchResults", search("a.example")) }
            started.await()
            engine.close()

            assertFalse(runtime.isClosed)
            assertEquals(
                Outcome.Failure(AppError.NotFound("Test Source is no longer available.")),
                engine.call("getSearchResults", search("a.example")),
            )

            gate.complete(Unit)
            val result = inFlight.await()

            assertEquals("""{"results":[],"metadata":{"status":201}}""", (result as Outcome.Success<JsonElement?>).value.toString())
            assertTrue(runtime.isClosed)
            assertEquals(
                Outcome.Failure(AppError.NotFound("Test Source is no longer available.")),
                engine.call("getSearchResults", search("a.example")),
            )
        }

    @Test
    fun `a late response does not evaluate on the closed runtime`() =
        realTime {
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val http =
                FakeSourceHttpClient {
                    started.complete(Unit)
                    gate.await()
                    FakeSourceHttpClient.ok("""{"ok":true}""")
                }
            val h = RealEngineHarness(http = http)
            val engine = h.loadOk(EngineSources.fireAndForget)
            val runtime = h.runtimes.runtimes.single()

            engine.call("getSearchResults", search("example.com"))
            started.await()
            engine.close()
            gate.complete(Unit)
            delay(100)

            assertTrue(runtime.isClosed)
            assertEquals(0, runtime.evaluatesAfterClose)
        }

    @Test
    fun `a late failure does not evaluate on the closed runtime`() =
        realTime {
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val http =
                FakeSourceHttpClient {
                    started.complete(Unit)
                    gate.await()
                    FakeSourceHttpClient.unreachable("connection lost")
                }
            val h = RealEngineHarness(http = http)
            val engine = h.loadOk(EngineSources.fireAndForget)
            val runtime = h.runtimes.runtimes.single()

            engine.call("getSearchResults", search("example.com"))
            started.await()
            engine.close()
            gate.completeExceptionally(IllegalStateException("connection lost"))
            delay(100)

            assertTrue(runtime.isClosed)
            assertEquals(0, runtime.evaluatesAfterClose)
        }

    @Test
    fun `a request still pending when the engine is closed is cancelled`() =
        realTime {
            val started = CompletableDeferred<Unit>()
            val cancelled = CompletableDeferred<Unit>()
            val http =
                FakeSourceHttpClient {
                    started.complete(Unit)
                    try {
                        CompletableDeferred<Unit>().await()
                    } finally {
                        cancelled.complete(Unit)
                    }
                    FakeSourceHttpClient.ok("")
                }
            val h = RealEngineHarness(http = http)
            val engine = h.loadOk(EngineSources.fireAndForget)

            engine.call("getSearchResults", search("example.com"))
            started.await()
            engine.close()

            cancelled.await()
        }

    @Test
    fun `an idle engine closes at once and a second close is harmless`() =
        realTime {
            val h = RealEngineHarness()
            val engine = h.loadOk(EngineSources.probe)

            engine.close()
            engine.close()

            assertTrue(
                h.runtimes.runtimes
                    .single()
                    .isClosed,
            )
        }

    @Test
    fun `many calls in a row leave the engine working`() =
        realTime {
            val h = RealEngineHarness()
            val engine = h.loadOk(EngineSources.withMethods("async ping(n) { return n + 1; }"))

            for (n in 0 until 300) {
                assertEquals(Outcome.Success<JsonElement?>(JsonPrimitive(n + 1)), engine.call("ping", listOf(JsonPrimitive(n))))
            }
        }
}
