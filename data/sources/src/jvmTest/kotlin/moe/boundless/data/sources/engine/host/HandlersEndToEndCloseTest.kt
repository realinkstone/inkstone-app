package moe.boundless.data.sources.engine.host

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.webview.ScriptResult
import moe.boundless.data.sources.descramble.ImageDescrambler
import moe.boundless.data.sources.engine.EngineSources
import moe.boundless.data.sources.engine.realTime
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.webview.BrowserVerifier
import moe.boundless.data.sources.webview.WebScriptRequest
import moe.boundless.data.sources.webview.WebViewScripts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The late reply cases of `js_engine_dispose_safety_test.dart`, with the real handlers: nothing is evaluated on a freed runtime. */
class HandlersEndToEndCloseTest {
    private val slow = listOf(JsonPrimitive("https://example.com/slow"))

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
            val h = HandlerEngineHarness(http = http)
            val engine = h.loadOk(EngineSources.fireAndForget)
            val runtime = h.runtimes.runtimes.single()

            engine.call("getSearchResults", emptyList())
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
            val h = HandlerEngineHarness(http = http)
            val engine = h.loadOk(EngineSources.fireAndForget)
            val runtime = h.runtimes.runtimes.single()

            engine.call("getSearchResults", emptyList())
            started.await()
            engine.close()
            gate.completeExceptionally(IllegalStateException("connection lost"))
            delay(100)

            assertTrue(runtime.isClosed)
            assertEquals(0, runtime.evaluatesAfterClose)
        }

    @Test
    fun `closing during a call keeps the runtime until the request in it is answered`() =
        realTime {
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val http =
                FakeSourceHttpClient {
                    started.complete(Unit)
                    gate.await()
                    FakeSourceHttpClient.ok("{}", status = 201)
                }
            val h = HandlerEngineHarness(http = http)
            val engine = h.loadOk()
            val runtime = h.runtimes.runtimes.single()

            val inFlight = async { engine.call("askStatus", slow) }
            started.await()
            engine.close()

            assertFalse(runtime.isClosed)
            assertEquals(Outcome.Failure(AppError.NotFound("Test Source is no longer available.")), engine.call("askStatus", slow))

            gate.complete(Unit)

            assertEquals(Outcome.Success(JsonPrimitive(201)), inFlight.await())
            assertTrue(runtime.isClosed)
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
            val h = HandlerEngineHarness(http = http)
            val engine = h.loadOk(EngineSources.fireAndForget)

            engine.call("getSearchResults", emptyList())
            started.await()
            engine.close()
            cancelled.await()

            assertEquals(
                0,
                h.runtimes.runtimes
                    .single()
                    .evaluatesAfterClose,
            )
        }

    @Test
    fun `late replies of the other handlers do not evaluate on the closed runtime either`() =
        realTime {
            val gate = CompletableDeferred<Unit>()
            val started = List(4) { CompletableDeferred<Unit>() }
            val h =
                HandlerEngineHarness(
                    http =
                        FakeSourceHttpClient {
                            started[0].complete(Unit)
                            gate.await()
                            FakeSourceHttpClient.ok("late")
                        },
                    descrambler =
                        object : ImageDescrambler {
                            override suspend fun descramble(
                                bytes: ByteArray,
                                headers: Map<String, String>,
                                recipe: String?,
                            ): Outcome<ByteArray> {
                                started[1].complete(Unit)
                                gate.await()
                                return Outcome.Success(bytes)
                            }
                        },
                    scripts =
                        object : WebViewScripts {
                            override suspend fun run(request: WebScriptRequest): ScriptResult {
                                started[2].complete(Unit)
                                gate.await()
                                return ScriptResult.Value(null)
                            }
                        },
                    verifier =
                        object : BrowserVerifier {
                            override suspend fun verify(url: String) {
                                started[3].complete(Unit)
                                gate.await()
                            }
                        },
                )
            val engine = h.loadOk()

            engine.call("fireAndForgetEverything", emptyList())
            started.awaitAll()
            engine.close()
            gate.complete(Unit)
            delay(100)

            assertTrue(
                h.runtimes.runtimes
                    .single()
                    .isClosed,
            )
            assertEquals(
                0,
                h.runtimes.runtimes
                    .single()
                    .evaluatesAfterClose,
            )
        }
}
