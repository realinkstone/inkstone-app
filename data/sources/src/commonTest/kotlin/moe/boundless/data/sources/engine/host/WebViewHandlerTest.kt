package moe.boundless.data.sources.engine.host

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.LogLevel
import moe.boundless.core.webview.ScriptResult
import moe.boundless.data.sources.engine.HostChannels
import moe.boundless.data.sources.engine.HostReply
import moe.boundless.data.sources.engine.obj
import moe.boundless.data.sources.fakes.FakeWebViewScripts
import moe.boundless.data.sources.webview.WebScriptRequest
import moe.boundless.data.sources.webview.WebViewScripts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `App.executeInWebView`: which address is checked, what the runner is asked, and that it resolves `{value}` or `{error}`. */
@OptIn(ExperimentalCoroutinesApi::class)
class WebViewHandlerTest {
    private val handler = WebViewHandler()

    private fun payload(vararg fields: Pair<String, JsonElement>): JsonObject = obj("id" to JsonPrimitive(1), *fields)

    private fun notAllowed(host: String) = errorOf("Host \"$host\" is not on this source's allowed hosts list.")

    private fun HandlerHarness.requests(): List<WebScriptRequest> = fakeScripts.requests

    @Test
    fun `the handler listens on the web view channel`() {
        assertEquals(HostChannels.WEB_VIEW, handler.channel)
    }

    @Test
    fun `a page given as markup is checked by its base url and runs with the defaults`() =
        runTest {
            val h = HandlerHarness(policy = allowing("allowed.example"))

            h.handle(handler, payload("html" to text("<p>hi</p>"), "baseUrl" to text("https://allowed.example/"), "script" to text("go()")))

            val expected =
                WebScriptRequest(
                    html = "<p>hi</p>",
                    url = null,
                    baseUrl = "https://allowed.example/",
                    script = "go()",
                    timeoutMillis = 45_000,
                    runBeforePageScripts = false,
                    sourceId = "ext",
                )
            assertEquals(listOf(expected), h.requests())
        }

    @Test
    fun `the source id and its allowed hosts travel with the request`() =
        runTest {
            val policy = allowing("allowed.example").also { it.allowedHostList = listOf("allowed.example", "*.cdn.example") }
            val h = HandlerHarness(policy = policy)

            h.handle(handler, payload("url" to text("https://allowed.example/p"), "script" to text("go()")))

            val sent = h.requests().single()
            assertEquals("ext", sent.sourceId)
            assertEquals(listOf("allowed.example", "*.cdn.example"), sent.allowedHosts)
        }

    @Test
    fun `a page given as an address runs with the options of the source`() =
        runTest {
            val h = HandlerHarness(policy = allowing("allowed.example"))

            h.handle(
                handler,
                payload(
                    "url" to text("https://allowed.example/page"),
                    "baseUrl" to text("https://allowed.example/"),
                    "script" to text("go()"),
                    "timeoutMs" to number(50),
                    "runBeforePageScripts" to JsonPrimitive(true),
                ),
            )

            val sent = h.requests().single()
            assertEquals("https://allowed.example/page", sent.url)
            assertEquals(null, sent.html)
            assertEquals(50, sent.timeoutMillis)
            assertTrue(sent.runBeforePageScripts)
        }

    @Test
    fun `a disallowed host resolves an error before the runner is touched`() =
        runTest {
            val h = HandlerHarness(policy = allowing("allowed.example"))

            val reply =
                h.handle(
                    handler,
                    payload(
                        "url" to text("https://blocked.example/page"),
                        "baseUrl" to text("https://blocked.example/"),
                    ),
                )

            assertEquals(notAllowed("blocked.example"), reply.resolved())
            assertEquals(emptyList(), h.requests())
        }

    @Test
    fun `the address checked is the url when there is one and the base url otherwise`() =
        runTest {
            val h = HandlerHarness(policy = allowing("allowed.example"), scripts = FakeWebViewScripts(ScriptResult.Value(null)))
            val allowed = text("https://allowed.example/")
            val blocked = text("https://blocked.example/")

            val urlBlocked = h.handle(handler, payload("url" to blocked, "baseUrl" to allowed))
            val baseNotChecked = h.handle(handler, payload("url" to allowed, "baseUrl" to blocked))
            val noUrl = h.handle(handler, payload("url" to JsonNull, "baseUrl" to blocked))

            assertEquals(notAllowed("blocked.example"), urlBlocked.resolved())
            assertEquals(valueOf(), baseNotChecked.resolved())
            assertEquals(notAllowed("blocked.example"), noUrl.resolved())
            assertEquals(1, h.requests().size)
        }

    @Test
    fun `a blank or non http address is refused with an empty host even when every host is allowed`() =
        runTest {
            val h = HandlerHarness()
            val base = "baseUrl" to text("https://example.com/")

            val blankUrl = h.handle(handler, payload("url" to text(""), base))
            val aboutBlank = h.handle(handler, payload("baseUrl" to text("about:blank")))
            val noAddress = h.handle(handler, payload("html" to text("<p/>")))
            val file = h.handle(handler, payload("url" to text("file:///etc/passwd"), base))
            val script = h.handle(handler, payload("url" to text("javascript:alert(1)"), base))

            for (reply in listOf(blankUrl, aboutBlank, noAddress, file, script)) assertEquals(notAllowed(""), reply.resolved())
            assertEquals(emptyList(), h.requests())
            assertEquals(emptyList(), h.policy.asked)
        }

    @Test
    fun `the host asked about is the destination and never the text before an at sign`() =
        runTest {
            val h = HandlerHarness(policy = allowing("allowed.example"))

            val reply = h.handle(handler, payload("url" to text("https://allowed.example@evil.example/")))

            assertEquals(notAllowed("evil.example"), reply.resolved())
            assertEquals(listOf("ext" to "evil.example"), h.policy.asked)
            assertEquals(emptyList(), h.requests())
        }

    @Test
    fun `a removed source resolves the same error as a host that is not allowed`() =
        runTest {
            val h = HandlerHarness(policy = removedSource())

            val reply = h.handle(handler, payload("url" to text("https://example.com/")))

            assertEquals(notAllowed("example.com"), reply.resolved())
            assertEquals(emptyList(), h.requests())
        }

    @Test
    fun `a timeout that is not a positive number is the default of 45 seconds`() =
        runTest {
            val h = HandlerHarness()
            val url = "url" to text("https://example.com/")

            h.handle(handler, payload(url))
            h.handle(handler, payload(url, "timeoutMs" to number(0)))
            h.handle(handler, payload(url, "timeoutMs" to number(-5)))
            h.handle(handler, payload(url, "timeoutMs" to number(0.4)))
            h.handle(handler, payload(url, "timeoutMs" to text("50")))
            h.handle(handler, payload(url, "timeoutMs" to JsonPrimitive(true)))
            h.handle(handler, payload(url, "timeoutMs" to JsonNull))

            assertEquals(List(7) { 45_000L }, h.requests().map { it.timeoutMillis })
        }

    @Test
    fun `a fractional timeout is cut to whole milliseconds`() =
        runTest {
            val h = HandlerHarness()

            h.handle(handler, payload("url" to text("https://example.com/"), "timeoutMs" to number(50.9)))

            assertEquals(50L, h.requests().single().timeoutMillis)
        }

    @Test
    fun `only a real true runs the script before the page scripts`() =
        runTest {
            val h = HandlerHarness()
            val url = "url" to text("https://example.com/")

            h.handle(handler, payload(url, "runBeforePageScripts" to JsonPrimitive(true)))
            h.handle(handler, payload(url, "runBeforePageScripts" to JsonPrimitive(false)))
            h.handle(handler, payload(url, "runBeforePageScripts" to text("true")))
            h.handle(handler, payload(url, "runBeforePageScripts" to number(1)))
            h.handle(handler, payload(url))

            assertEquals(listOf(true, false, false, false, false), h.requests().map { it.runBeforePageScripts })
        }

    @Test
    fun `a missing script and a missing base url are empty text`() =
        runTest {
            val h = HandlerHarness()

            h.handle(handler, payload("url" to text("https://example.com/")))

            val sent = h.requests().single()
            assertEquals("", sent.script)
            assertEquals("", sent.baseUrl)
        }

    @Test
    fun `a reported value resolves as value with the JSON parsed`() =
        runTest {
            val h = HandlerHarness(scripts = FakeWebViewScripts(ScriptResult.Value("""{"pages":["a","b"],"n":2}""")))

            val reply = h.handle(handler, payload("url" to text("https://example.com/")))

            val expected = obj("pages" to JsonArray(listOf(text("a"), text("b"))), "n" to number(2))
            assertEquals(valueOf(expected), reply.resolved())
        }

    @Test
    fun `a script that reported nothing resolves a null value`() =
        runTest {
            val h = HandlerHarness(scripts = FakeWebViewScripts(ScriptResult.Value(null)))
            val h2 = HandlerHarness(scripts = FakeWebViewScripts(ScriptResult.Value("null")))

            assertEquals(valueOf(), h.handle(handler, payload("url" to text("https://example.com/"))).resolved())
            assertEquals(valueOf(), h2.handle(handler, payload("url" to text("https://example.com/"))).resolved())
        }

    @Test
    fun `a failure of the script resolves an error with its message`() =
        runTest {
            val h = HandlerHarness(scripts = FakeWebViewScripts(ScriptResult.Failure("timed out after 50ms")))

            val reply = h.handle(handler, payload("url" to text("https://example.com/"), "timeoutMs" to number(50)))

            assertEquals(errorOf("timed out after 50ms"), reply.resolved())
        }

    @Test
    fun `a result that is not JSON resolves an error and does not throw`() =
        runTest {
            val h = HandlerHarness(scripts = FakeWebViewScripts(ScriptResult.Value("{broken")))

            val reply = h.handle(handler, payload("url" to text("https://example.com/")))

            assertEquals(errorOf("The script reported a result that could not be read."), reply.resolved())
        }

    @Test
    fun `a runner that throws resolves an error and is recorded`() =
        runTest {
            val h =
                HandlerHarness(
                    scripts =
                        object : WebViewScripts {
                            override suspend fun run(request: WebScriptRequest): ScriptResult = error("no host")
                        },
                )

            val reply = h.handle(handler, payload("url" to text("https://example.com/")))

            assertEquals(errorOf("The script could not be run."), reply.resolved())
            assertEquals(
                LogLevel.Warning,
                h.log.entries
                    .single()
                    .level,
            )
        }

    @Test
    fun `cancelling the handler is not swallowed`() =
        runTest {
            val h =
                HandlerHarness(
                    scripts =
                        object : WebViewScripts {
                            override suspend fun run(request: WebScriptRequest): ScriptResult = CompletableDeferred<ScriptResult>().await()
                        },
                )
            var reply: HostReply? = null
            val job = launch { reply = h.handle(handler, payload("url" to text("https://example.com/"))) }
            runCurrent()

            job.cancel()
            runCurrent()

            assertTrue(job.isCancelled)
            assertNull(reply)
        }
}
