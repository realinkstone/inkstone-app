package moe.boundless.data.sources.http

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.core.webview.ChallengeRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SourceHttpClientChallengeTest {
    private val site = "https://example.com"

    @Test
    fun `a plain 403 from the site is handed back and no check is solved`() =
        runTest {
            val harness = HttpHarness { FakeHttpTransport.ok("Forbidden", status = 403) }

            val response = harness.get("$site/a").success()

            assertEquals(403, response.status)
            assertEquals(0, harness.solver.requests.size)
        }

    @Test
    fun `a challenged GET is solved for its own address as the device's browser`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))

            harness.get("$site/feed?page=2", mapOf("User-Agent" to "iPhone Safari"))

            assertEquals(
                listOf(ChallengeRequest(url = "$site/feed?page=2", origin = site, userAgent = DEVICE_AGENT)),
                harness.solver.requests,
            )
        }

    @Test
    fun `a challenged POST is solved against the site root`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))

            harness.post("$site/api/search", "{}")

            assertEquals(listOf(ChallengeRequest(url = site, origin = site, userAgent = DEVICE_AGENT)), harness.solver.requests)
        }

    @Test
    fun `a challenged GET with a body is solved against the site root`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))

            harness.client.send(SourceRequest("GET", "$site/api", body = "{}"))

            assertEquals(
                site,
                harness.solver.requests
                    .single()
                    .url,
            )
        }

    @Test
    fun `a check that cannot be cleared is a challenge error for the site`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))

            val error = harness.get("$site/a").failure()

            assertEquals(AppError.Challenge(site, "Could not get past example.com's Cloudflare check."), error)
        }

    @Test
    fun `the origin of a challenge error is the parsed one`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))

            val error = harness.get("HTTPS://Example.COM:443/a").failure()

            assertEquals(AppError.Challenge(site, "Could not get past example.com's Cloudflare check."), error)
        }

    @Test
    fun `a site on another port keeps its port in the origin and not in the host`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))

            val error = harness.get("$site:8443/a").failure()

            assertEquals(AppError.Challenge("$site:8443", "Could not get past example.com's Cloudflare check."), error)
        }

    @Test
    fun `a solved GET with no browser page is retried once with the new session`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck(), FakeHttpTransport.ok("real page")))
            harness.solvesWith(harness.session(site), html = null)

            val response = harness.get("$site/a").success()

            assertEquals("real page", response.body)
            assertEquals(2, harness.transport.requests.size)
        }

    @Test
    fun `a solved GET with no browser page that is still challenged fails`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))
            harness.solvesWith(harness.session(site), html = null)

            val error = harness.get("$site/a").failure()

            assertEquals(AppError.Challenge(site, "Still challenged after solving example.com's check."), error)
            assertEquals(2, harness.transport.requests.size)
        }

    @Test
    fun `a solved POST is retried once with the new session and ignores the browser page`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck(), FakeHttpTransport.ok("{\"ok\":true}")))
            harness.solvesWith(harness.session(site), html = "<html>browser</html>")

            val response = harness.post("$site/api", "{\"q\":1}").success()

            assertEquals("{\"ok\":true}", response.body)
            val retry = harness.transport.requests[1]
            assertEquals("POST", retry.method)
            assertEquals("{\"q\":1}", retry.body)
            assertEquals("cf_clearance=abc", retry.headers["Cookie"])
        }

    @Test
    fun `a retry that is still challenged fails with the still challenged text`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))
            harness.solvesWith(harness.session(site), html = null)

            val error = harness.post("$site/api").failure()

            assertEquals(AppError.Challenge(site, "Still challenged after solving example.com's check."), error)
            assertEquals(2, harness.transport.requests.size)
        }

    @Test
    fun `there is only one retry after a solve`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))
            harness.solvesWith(harness.session(site), html = null)

            harness.post("$site/api")

            assertEquals(2, harness.transport.requests.size)
            assertEquals(1, harness.solver.requests.size)
        }

    @Test
    fun `a network failure on the retry is a network error`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck(), FakeHttpTransport.unreachable("reset")))
            harness.solvesWith(harness.session(site), html = null)

            val error = harness.get("$site/a").failure()

            assertEquals(AppError.Network("Could not reach example.com: reset"), error)
        }

    @Test
    fun `a challenge reply is never cached`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))

            harness.get("$site/a")

            assertEquals(0, harness.client.cache.entryCount())
        }

    @Test
    fun `a refused session save still answers a cookie bridge request and records a warning`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck(), FakeHttpTransport.ok("real page")))
            harness.solvesWith(harness.session(site), html = "<html/>")
            harness.sessions.failure = AppError.Storage("Secure storage is locked.")

            val response = harness.get("$site/a").success()

            assertEquals("real page", response.body)
            assertEquals(
                listOf(InMemoryErrorLog.Entry("Could not keep the example.com session: Secure storage is locked.", LogLevel.Warning)),
                harness.log.entries,
            )
        }

    @Test
    fun `a refused session save still answers a passthrough request and records a warning`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))
            harness.solvesWith(harness.session(site), html = "<html>browser</html>")
            harness.sessions.failure = AppError.Storage("Secure storage is locked.")

            val response = harness.get("$site/a").success()

            assertEquals("<html>browser</html>", response.body)
            assertEquals(
                listOf(InMemoryErrorLog.Entry("Could not keep the example.com session: Secure storage is locked.", LogLevel.Warning)),
                harness.log.entries,
            )
        }

    @Test
    fun `a session that is kept records nothing`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck(), FakeHttpTransport.ok("real page")))
            harness.solvesWith(harness.session(site), html = "<html/>")

            harness.get("$site/a")

            assertEquals(0, harness.log.entries.size)
        }

    @Test
    fun `cancelling the caller during a solve withdraws it`() =
        runTest {
            val harness = HttpHarness(inOrder(cloudflareCheck()))
            harness.solver.respond = { null }

            val call = launch { harness.get("$site/a") }
            runCurrent()
            assertEquals(1, harness.solver.requests.size)

            call.cancel()
            runCurrent()

            assertEquals(1, harness.solver.cancelled)
            assertTrue(call.isCancelled)
        }
}
