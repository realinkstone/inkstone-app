package moe.boundless.data.sources.http

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class SourceHttpClientCooldownTest {
    private val site = "https://example.com"
    private val cooldownText =
        "example.com just failed its Cloudflare check; waiting a moment before trying again rather than repeating a solve that just failed."

    private suspend fun HttpHarness.failASolve() {
        get("$site/first")
    }

    @Test
    fun `a site that just failed its check fails fast`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))
            harness.failASolve()
            val requests = harness.transport.requests.size
            val solves = harness.solver.requests.size

            val error = harness.get("$site/second").failure()

            assertEquals(AppError.Challenge(site, cooldownText), error)
            assertEquals(requests, harness.transport.requests.size)
            assertEquals(solves, harness.solver.requests.size)
        }

    @Test
    fun `the cooldown is a challenge error and not a network error`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))
            harness.failASolve()

            val error = harness.get("$site/second").failure()

            assertEquals(site, (error as AppError.Challenge).origin)
        }

    @Test
    fun `the cooldown lasts 20 seconds`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))
            harness.failASolve()
            val solves = harness.solver.requests.size

            harness.clock.advance(19.seconds)
            assertEquals(AppError.Challenge(site, cooldownText), harness.get("$site/second").failure())
            assertEquals(solves, harness.solver.requests.size)

            harness.clock.advance(1.seconds)
            harness.get("$site/third")
            assertEquals(solves + 1, harness.solver.requests.size)
        }

    @Test
    fun `a request after the cooldown reaches the network again`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck(), FakeHttpTransport.ok("real page")))
            harness.failASolve()
            harness.clock.advance(20.seconds)

            val response = harness.get("$site/second").success()

            assertEquals("real page", response.body)
        }

    @Test
    fun `the cooldown covers writes too`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))
            harness.failASolve()

            val error = harness.post("$site/api").failure()

            assertEquals(AppError.Challenge(site, cooldownText), error)
        }

    @Test
    fun `another site is not held back`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck(), FakeHttpTransport.ok("other page")))
            harness.failASolve()

            val response = harness.get("https://other.example/a").success()

            assertEquals("other page", response.body)
        }

    @Test
    fun `the same host on another port is another site`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck(), FakeHttpTransport.ok("other port")))
            harness.failASolve()

            val response = harness.get("$site:8443/a").success()

            assertEquals("other port", response.body)
        }

    @Test
    fun `an answer from the cache is served during the cooldown`() =
        runTest {
            val harness = HttpHarness(inOrder(FakeHttpTransport.ok("cached"), cloudflareCheck()))
            harness.get("$site/cached")
            harness.get("$site/other")

            val response = harness.get("$site/cached").success()

            assertEquals("cached", response.body)
        }

    @Test
    fun `a challenge that is still there after a solve starts the cooldown`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))
            harness.solvesWith(harness.session(site), html = null)
            harness.post("$site/api")
            val requests = harness.transport.requests.size

            val error = harness.post("$site/api").failure()

            assertEquals(AppError.Challenge(site, cooldownText), error)
            assertEquals(requests, harness.transport.requests.size)
        }

    @Test
    fun `a failed web view load starts the cooldown`() =
        runTest {
            val harness = HttpHarness()
            harness.sessions.save(harness.session(site, mode = moe.boundless.data.sources.webview.ChallengeMode.WebviewPassthrough))
            harness.get("$site/a")

            val error = harness.get("$site/b").failure()

            assertEquals(AppError.Challenge(site, cooldownText), error)
        }

    @Test
    fun `a plain 403 does not start a cooldown`() =
        runTest {
            val harness = HttpHarness { FakeHttpTransport.ok("Forbidden", status = 403) }
            harness.get("$site/a")

            val response = harness.get("$site/b").success()

            assertEquals(403, response.status)
        }

    @Test
    fun `a failure to reach the site does not start a cooldown`() =
        runTest {
            val harness = HttpHarness(inOrder(FakeHttpTransport.unreachable("down"), FakeHttpTransport.ok("back")))
            harness.get("$site/a")

            val response = harness.get("$site/b").success()

            assertEquals("back", response.body)
        }

    @Test
    fun `the cooldown message names the host without its port`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))
            harness.get("$site:8443/first")

            val error = harness.get("$site:8443/second").failure()

            assertEquals(AppError.Challenge("$site:8443", cooldownText), error)
        }
}
