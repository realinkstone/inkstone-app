package moe.boundless.data.sources.engine.host

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.LogLevel
import moe.boundless.data.sources.engine.HostChannels
import moe.boundless.data.sources.engine.HostReply
import moe.boundless.data.sources.engine.obj
import moe.boundless.data.sources.webview.BrowserVerifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `App.requestBrowserVerification`: the same address check as `executeInWebView`, and then the page is shown. */
@OptIn(ExperimentalCoroutinesApi::class)
class VerifyHandlerTest {
    private val handler = VerifyHandler()

    private fun payload(url: JsonPrimitive?): JsonObject =
        if (url ==
            null
        ) {
            obj("id" to JsonPrimitive(1))
        } else {
            obj("id" to JsonPrimitive(1), "url" to url)
        }

    private fun notAllowed(host: String) = errorOf("Host \"$host\" is not on this source's allowed hosts list.")

    @Test
    fun `the handler listens on the verify channel`() {
        assertEquals(HostChannels.VERIFY, handler.channel)
    }

    @Test
    fun `an allowed address is shown as written and resolves undefined`() =
        runTest {
            val h = HandlerHarness(policy = allowing("allowed.example"))

            val reply = h.handle(handler, payload(text("https://allowed.example/check?token=1")))

            assertNull(reply.resolved())
            assertEquals(listOf("https://allowed.example/check?token=1"), h.fakeVerifier.urls)
        }

    @Test
    fun `a host off the allowlist resolves an error with its name and shows nothing`() =
        runTest {
            val h = HandlerHarness(policy = allowing("allowed.example"))

            val reply = h.handle(handler, payload(text("https://blocked.example/")))

            assertEquals(notAllowed("blocked.example"), reply.resolved())
            assertEquals(emptyList(), h.fakeVerifier.urls)
        }

    @Test
    fun `an address that is not http or https is refused with an empty host even when every host is allowed`() =
        runTest {
            val h = HandlerHarness()
            val addresses =
                listOf("about:blank", "file:///etc/passwd", "javascript:alert(1)", "ftp://example.com/", "/relative", "", "https://")

            for (address in addresses) assertEquals(notAllowed(""), h.handle(handler, payload(text(address))).resolved(), address)

            assertEquals(emptyList(), h.fakeVerifier.urls)
            assertEquals(emptyList(), h.policy.asked)
        }

    @Test
    fun `a missing or non text url is refused like a blank one`() =
        runTest {
            val h = HandlerHarness()

            assertEquals(notAllowed(""), h.handle(handler, payload(null)).resolved())
            assertEquals(notAllowed(""), h.handle(handler, payload(JsonPrimitive(5))).resolved())
            assertEquals(notAllowed(""), h.handle(handler, payload(JsonNull)).resolved())
            assertEquals(emptyList(), h.fakeVerifier.urls)
        }

    @Test
    fun `the host asked about is the destination and never the text before an at sign`() =
        runTest {
            val h = HandlerHarness(policy = allowing("allowed.example"))

            val reply = h.handle(handler, payload(text("https://allowed.example@evil.example/")))

            assertEquals(notAllowed("evil.example"), reply.resolved())
            assertEquals(listOf("ext" to "evil.example"), h.policy.asked)
            assertEquals(emptyList(), h.fakeVerifier.urls)
        }

    @Test
    fun `a removed source resolves the same error as a host that is not allowed`() =
        runTest {
            val h = HandlerHarness(policy = removedSource())

            val reply = h.handle(handler, payload(text("https://example.com/")))

            assertEquals(notAllowed("example.com"), reply.resolved())
            assertEquals(emptyList(), h.fakeVerifier.urls)
        }

    @Test
    fun `the reply waits until the reader closes the page`() =
        runTest {
            val closed = CompletableDeferred<Unit>()
            val shown = mutableListOf<String>()
            val h =
                HandlerHarness(
                    verifier =
                        object : BrowserVerifier {
                            override suspend fun verify(url: String) {
                                shown += url
                                closed.await()
                            }
                        },
                )
            var reply: HostReply? = null
            launch { reply = h.handle(handler, payload(text("https://example.com/"))) }
            runCurrent()

            assertEquals(listOf("https://example.com/"), shown)
            assertNull(reply)

            closed.complete(Unit)
            runCurrent()

            assertEquals(HostReply.Resolve(null), reply)
        }

    @Test
    fun `a verifier that throws resolves an error and is recorded`() =
        runTest {
            val h =
                HandlerHarness(
                    verifier =
                        object : BrowserVerifier {
                            override suspend fun verify(url: String) = error("no window")
                        },
                )

            val reply = h.handle(handler, payload(text("https://example.com/")))

            assertEquals(errorOf("The page could not be shown."), reply.resolved())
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
                    verifier =
                        object : BrowserVerifier {
                            override suspend fun verify(url: String) = CompletableDeferred<Unit>().await()
                        },
                )
            var reply: HostReply? = null
            val job = launch { reply = h.handle(handler, payload(text("https://example.com/"))) }
            runCurrent()

            job.cancel()
            runCurrent()

            assertTrue(job.isCancelled)
            assertNull(reply)
        }
}
