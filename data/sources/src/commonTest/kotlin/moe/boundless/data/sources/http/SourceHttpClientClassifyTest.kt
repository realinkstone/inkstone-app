package moe.boundless.data.sources.http

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.data.sources.webview.ChallengeMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class SourceHttpClientClassifyTest {
    private val site = "https://example.com"

    @Test
    fun `a solved GET whose plain retry works is a cookie bridge`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck(), FakeHttpTransport.ok("real page")))
            harness.solvesWith(harness.session(site, mode = ChallengeMode.WebviewPassthrough), html = "<html>browser</html>")

            val response = harness.get("$site/a").success()

            assertEquals("real page", response.body)
            assertEquals(2, harness.transport.requests.size)
            assertEquals(ChallengeMode.CookieBridge, harness.sessions.sessionFor(site)?.mode)
        }

    @Test
    fun `the plain retry carries the new session`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck(), FakeHttpTransport.ok("real page")))
            harness.solvesWith(harness.session(site, cookies = "cf_clearance=fresh", agent = "Browser/9"), html = "<html/>")

            harness.get("$site/a", mapOf("User-Agent" to "SourceAgent/1.0"))

            val first = harness.transport.requests[0].headers
            val retry = harness.transport.requests[1].headers
            assertEquals("SourceAgent/1.0", first["User-Agent"])
            assertNull(first["Cookie"])
            assertEquals("Browser/9", retry["User-Agent"])
            assertEquals("cf_clearance=fresh", retry["Cookie"])
        }

    @Test
    fun `a solved GET whose plain retry is still challenged is served from the browser page`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))
            harness.solvesWith(harness.session(site), html = "<html>browser</html>")

            val response = harness.get("$site/a").success()

            assertEquals(200, response.status)
            assertEquals(emptyMap(), response.headers)
            assertEquals("<html>browser</html>", response.body)
            assertEquals(2, harness.transport.requests.size)
            assertEquals(ChallengeMode.WebviewPassthrough, harness.sessions.sessionFor(site)?.mode)
        }

    @Test
    fun `a solved GET with no session in the store is served from the browser page`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))
            harness.solvesWith(session = null, html = "<html>browser</html>")

            val response = harness.get("$site/a").success()

            assertEquals("<html>browser</html>", response.body)
            assertEquals(1, harness.transport.requests.size)
            assertNull(harness.sessions.sessionFor(site))
        }

    @Test
    fun `a network failure while classifying is a network error`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck(), FakeHttpTransport.unreachable("reset")))
            harness.solvesWith(harness.session(site), html = "<html/>")

            val error = harness.get("$site/a").failure()

            assertEquals(AppError.Network("Could not reach example.com: reset"), error)
        }

    @Test
    fun `later requests to a cookie bridge site reuse the session without a new solve`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck(), FakeHttpTransport.ok("real page"), FakeHttpTransport.ok("second")))
            harness.solvesWith(harness.session(site), html = "<html/>")
            harness.get("$site/a")

            val second = harness.get("$site/b").success()

            assertEquals("second", second.body)
            assertEquals(1, harness.solver.requests.size)
            assertEquals(
                "cf_clearance=abc",
                harness.transport.requests
                    .last()
                    .headers["Cookie"],
            )
        }

    @Test
    fun `later GETs to a passthrough site are served from the browser`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))
            harness.solvesWith(harness.session(site, agent = "Browser/9"), html = "<html>first</html>")
            harness.get("$site/a")
            harness.solvesWith(session = null, html = "<html>second</html>")
            val before = harness.transport.requests.size

            val second = harness.get("$site/b").success()

            assertEquals("<html>second</html>", second.body)
            assertEquals(before, harness.transport.requests.size)
            assertEquals(ChallengeRequest("$site/b", site, "Browser/9"), harness.solver.requests.last())
        }

    @Test
    fun `an answer from the browser page is cached like any success`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))
            harness.solvesWith(harness.session(site), html = "<html>browser</html>")
            harness.get("$site/a")
            val before = harness.transport.requests.size

            val again = harness.get("$site/a").success()

            assertEquals("<html>browser</html>", again.body)
            assertEquals(before, harness.transport.requests.size)
        }
}
