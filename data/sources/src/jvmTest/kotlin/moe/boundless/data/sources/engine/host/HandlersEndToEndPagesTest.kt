package moe.boundless.data.sources.engine.host

import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.webview.ScriptResult
import moe.boundless.data.sources.engine.HostAccess
import moe.boundless.data.sources.engine.obj
import moe.boundless.data.sources.engine.realTime
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeImageDescrambler
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.fakes.FakeWebViewScripts
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** `descrambleImage`, `requestBrowserVerification` and `executeInWebView` through a real script. */
class HandlersEndToEndPagesTest {
    private val allowedOnly = FakeHostPolicy { _, host -> if (host == "allowed.example") HostAccess.Allowed else HostAccess.HostNotAllowed }

    @Test
    fun `the bytes of an image response reach the descrambler exactly and come back as base64`() =
        realTime {
            val body =
                charArrayOf(
                    0x89.toChar(),
                    'P',
                    'N',
                    'G',
                    '\r',
                    '\n',
                    0x1A.toChar(),
                    '\n',
                    0.toChar(),
                    0xFF.toChar(),
                ).concatToString()
            val http =
                FakeSourceHttpClient {
                    FakeSourceHttpClient.ok(
                        body,
                        headers =
                            mapOf(
                                "x-enc-seed" to "5",
                                "content-type" to "image/png",
                            ),
                    )
                }
            val h = HandlerEngineHarness(http = http)
            val engine = h.loadOk()

            val result = engine.call("image", listOf(text("https://cdn.example/p.png")))

            val call = h.fakeDescrambler.calls.single()
            assertContentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0xFF.toByte()), call.first)
            assertEquals(mapOf("x-enc-seed" to "5", "content-type" to "image/png"), call.second)
            assertEquals("""{"base64":"iVBORw0KGgoA/w=="}""", result.asText())
        }

    @Test
    fun `real base64 from a source is decoded and the result is encoded again`() =
        realTime {
            val h = HandlerEngineHarness(descrambler = FakeImageDescrambler { _, _ -> Outcome.Success(byteArrayOf(9, 8, 7)) })
            val engine = h.loadOk()

            val result =
                engine.call(
                    "descramble",
                    listOf(
                        obj(
                            "base64" to text("AAEC/w=="),
                            "headers" to obj("x-scramble-grid" to text("5x5")),
                        ),
                    ),
                )

            assertContentEquals(
                byteArrayOf(0, 1, 2, -1),
                h.fakeDescrambler.calls
                    .single()
                    .first,
            )
            assertEquals(
                mapOf("x-scramble-grid" to "5x5"),
                h.fakeDescrambler.calls
                    .single()
                    .second,
            )
            assertEquals("""{"base64":"CQgH"}""", result.asText())
        }

    @Test
    fun `an image the descrambler cannot read is an error value and not a rejection`() =
        realTime {
            val failing = FakeImageDescrambler { _, _ -> Outcome.Failure(AppError.Parse("Image too small to reassemble a 5x5 tile grid")) }
            val engine = HandlerEngineHarness(descrambler = failing).loadOk()

            val result = engine.call("descramble", listOf(obj("base64" to text("AAEC/w=="))))

            assertEquals("""{"error":"Image too small to reassemble a 5x5 tile grid"}""", result.asText())
        }

    @Test
    fun `a descramble request that cannot be read is an error value too`() =
        realTime {
            val engine = HandlerEngineHarness().loadOk()

            val result = engine.call("descramble", listOf(obj("base64" to JsonPrimitive(5))))

            assertEquals("""{"error":"The image bytes could not be read."}""", result.asText())
        }

    @Test
    fun `an allowed address is shown and the source gets undefined when the reader closes it`() =
        realTime {
            val h = HandlerEngineHarness(policy = allowedOnly)
            val engine = h.loadOk()

            val result = engine.call("verify", listOf(text("https://allowed.example/check")))

            assertEquals("""{"reply":"undefined"}""", result.asText())
            assertEquals(listOf("https://allowed.example/check"), h.fakeVerifier.urls)
        }

    @Test
    fun `a refused verification address shows nothing and resolves an error`() =
        realTime {
            val h = HandlerEngineHarness(policy = allowedOnly)
            val engine = h.loadOk()

            val blocked = engine.call("verify", listOf(text("https://blocked.example/check")))
            val file = engine.call("verify", listOf(text("file:///etc/passwd")))

            assertEquals("""{"reply":{"error":"Host \"blocked.example\" is not on this source's allowed hosts list."}}""", blocked.asText())
            assertEquals("""{"reply":{"error":"Host \"\" is not on this source's allowed hosts list."}}""", file.asText())
            assertEquals(emptyList(), h.fakeVerifier.urls)
        }

    @Test
    fun `a web view script on a disallowed host is rejected before it is dispatched`() =
        realTime {
            val h = HandlerEngineHarness(policy = allowedOnly)
            val engine = h.loadOk()

            val result = engine.call("webViewOrThrow", listOf(text("blocked.example")))

            val error = assertIs<Outcome.Failure>(result).error
            assertEquals(AppError.Source("Test Source failed: Host \"blocked.example\" is not on this source's allowed hosts list."), error)
            assertEquals(emptyList(), h.fakeScripts.requests)
        }

    @Test
    fun `a web view script on an allowed host passes the check through to a dispatch attempt`() =
        realTime {
            val h = HandlerEngineHarness(policy = allowedOnly, scripts = FakeWebViewScripts(ScriptResult.Failure("timed out after 50ms")))
            val engine = h.loadOk()

            val result = engine.call("webViewOrThrow", listOf(text("allowed.example")))

            val error = assertIs<Outcome.Failure>(result).error
            assertEquals(AppError.Source("Test Source failed: timed out after 50ms"), error)
            val sent = h.fakeScripts.requests.single()
            assertEquals("https://allowed.example/page", sent.url)
            assertEquals("https://allowed.example/", sent.baseUrl)
            assertEquals(50, sent.timeoutMillis)
        }

    @Test
    fun `a web view result reaches the source as value`() =
        realTime {
            val h = HandlerEngineHarness(scripts = FakeWebViewScripts(ScriptResult.Value("""{"pages":["a","b"]}""")))
            val engine = h.loadOk()

            val result =
                engine.call(
                    "webView",
                    listOf(
                        obj(
                            "html" to text("<p/>"),
                            "baseUrl" to text("https://example.com/"),
                            "script" to text("x"),
                        ),
                    ),
                )

            assertEquals("""{"value":{"pages":["a","b"]}}""", result.asText())
            val sent = h.fakeScripts.requests.single()
            assertEquals("<p/>", sent.html)
            assertEquals(45_000, sent.timeoutMillis)
            assertEquals(false, sent.runBeforePageScripts)
        }

    @Test
    fun `a web view call with a zero timeout and a truthy flag is defaulted and coerced by the prelude`() =
        realTime {
            val h = HandlerEngineHarness(scripts = FakeWebViewScripts(ScriptResult.Value(null)))
            val engine = h.loadOk()

            val result =
                engine.call(
                    "webView",
                    listOf(
                        obj(
                            "url" to text("https://example.com/"),
                            "baseUrl" to text("https://example.com/"),
                            "script" to text("x"),
                            "timeoutMs" to JsonPrimitive(0),
                            "runBeforePageScripts" to text("yes"),
                        ),
                    ),
                )

            assertEquals("""{"value":null}""", result.asText())
            val sent = h.fakeScripts.requests.single()
            assertEquals(45_000, sent.timeoutMillis)
            assertEquals(true, sent.runBeforePageScripts)
        }
}
