package moe.boundless.data.sources.embed

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.engine.HostAccess
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.runtime.ViewerInitiated
import moe.boundless.data.sources.webview.challenge.ChallengedPages
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The one way a resolver reaches the network. */
class EmbedHttpTest {
    @Test
    fun `an address off the source's hosts is refused before any request`() =
        runTest {
            val client = FakeSourceHttpClient()
            val http = embedHttp(client, policyFor("lmanime.com"))

            val reply = http.get("https://www.dailymotion.com/player/metadata/video/x1")

            assertEquals(
                AppError.Blocked("Host \"www.dailymotion.com\" is not on this source's allowed hosts list."),
                assertIs<Outcome.Failure>(reply).error,
            )
            assertTrue(client.requests.isEmpty())
        }

    @Test
    fun `an address that is not http is refused and a removed source is not found`() =
        runTest {
            val client = FakeSourceHttpClient()

            val notHttp = embedHttp(client).get("ftp://example.com/a")
            val removed = embedHttp(client, FakeHostPolicy { _, _ -> HostAccess.SourceNotInstalled }).get("https://example.com/a")

            assertIs<AppError.Blocked>(assertIs<Outcome.Failure>(notHttp).error)
            assertIs<AppError.NotFound>(assertIs<Outcome.Failure>(removed).error)
            assertTrue(client.requests.isEmpty())
        }

    @Test
    fun `a request made for the viewer carries the viewer mark and one made otherwise does not`() =
        runTest {
            var marked = false
            val client =
                FakeSourceHttpClient {
                    marked = currentCoroutineContext()[ViewerInitiated.Key] != null
                    FakeSourceHttpClient.ok("x")
                }
            val http = embedHttp(client)

            http.get("https://example.com/a")
            withContext(ViewerInitiated) { http.get("https://example.com/b") }

            assertTrue(marked)
            assertEquals("GET", client.requests.last().method)
        }

    @Test
    fun `a status other than 2xx is an http failure for text`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok("nope", status = 403) }

            val reply = embedHttp(client).text("https://example.com/a", "Example")

            assertEquals(AppError.Http(403, "Example answered HTTP 403."), assertIs<Outcome.Failure>(reply).error)
        }

    @Test
    fun `a security check is reported for the origin the policy allowed`() =
        runTest {
            val client = FakeSourceHttpClient { Outcome.Failure(AppError.Challenge("https://elsewhere.example", "Could not get past it.")) }

            val reply = embedHttp(client).get("https://Example.com:8443/a")

            assertEquals(AppError.Challenge("https://example.com:8443", "Could not get past it."), assertIs<Outcome.Failure>(reply).error)
        }

    @Test
    fun `a security check notes the page it was met at for Verify`() =
        runTest {
            val pages = ChallengedPages()
            val client = FakeSourceHttpClient { Outcome.Failure(AppError.Challenge("https://elsewhere.example", "Could not get past it.")) }

            EmbedHttp("ext", client, FakeHostPolicy(), pages).get("https://Example.com:8443/watch/1?token=SECRET#frag")

            assertEquals("https://example.com:8443/watch/1", pages.pageFor("ext", "https://example.com:8443"))
        }

    @Test
    fun `an answer that is not a check notes no page`() =
        runTest {
            val pages = ChallengedPages()

            EmbedHttp("ext", FakeSourceHttpClient(), FakeHostPolicy(), pages).get("https://example.com/watch/1")

            assertNull(pages.pageFor("ext", "https://example.com"))
        }

    @Test
    fun `a port is not part of the host the policy sees`() =
        runTest {
            val client = FakeSourceHttpClient()
            val policy = policyFor("mp4upload.com", "*.mp4upload.com")

            embedHttp(client, policy).get("https://a4.mp4upload.com:183/d/token/video.mp4")

            assertEquals(listOf("ext" to "a4.mp4upload.com"), policy.asked)
            assertEquals(1, client.requests.size)
        }
}
