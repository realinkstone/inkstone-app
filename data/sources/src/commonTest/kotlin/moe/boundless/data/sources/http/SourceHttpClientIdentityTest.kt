package moe.boundless.data.sources.http

import kotlinx.coroutines.test.runTest
import moe.boundless.data.sources.webview.ChallengeMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SourceHttpClientIdentityTest {
    private val site = "https://example.com"

    private fun HttpHarness.lastHeaders() = transport.requests.last().headers

    private fun Map<String, String>.named(name: String) = entries.filter { it.key.equals(name, ignoreCase = true) }

    @Test
    fun `a request that names no browser speaks as the device's own`() =
        runTest {
            val harness = HttpHarness()

            harness.get("$site/a")

            assertEquals(DEVICE_AGENT, harness.lastHeaders()["User-Agent"])
        }

    @Test
    fun `the device agent is read from the host installed now`() =
        runTest {
            val harness = HttpHarness()
            harness.registry.host =
                moe.boundless.data.sources.fakes
                    .FakeWebViewHost("Replaced/2.0")

            harness.get("$site/a")

            assertEquals("Replaced/2.0", harness.lastHeaders()["User-Agent"])
        }

    @Test
    fun `a source's own user agent is kept in any case and never doubled`() =
        runTest {
            val harness = HttpHarness()

            harness.get("$site/a", mapOf("user-agent" to "SourceAgent/1.0", "Accept" to "text/html"))

            val headers = harness.lastHeaders()
            assertEquals("SourceAgent/1.0", headers["User-Agent"])
            assertEquals(1, headers.named("user-agent").size)
            assertEquals("text/html", headers["Accept"])
        }

    @Test
    fun `an empty user agent from a source counts as absent`() =
        runTest {
            val harness = HttpHarness()

            harness.get("$site/a", mapOf("User-Agent" to ""))

            assertEquals(DEVICE_AGENT, harness.lastHeaders()["User-Agent"])
        }

    @Test
    fun `a solved origin reuses the user agent and cookies its clearance was issued to`() =
        runTest {
            val harness = HttpHarness()
            harness.sessions.save(harness.session(site, cookies = "cf_clearance=abc", agent = "SolvedAgent/2.0"))

            harness.get("$site/feed", mapOf("cookie" to "stale=1", "User-Agent" to "SourceAgent/1.0"))

            val headers = harness.lastHeaders()
            assertEquals("SolvedAgent/2.0", headers["User-Agent"])
            assertEquals("cf_clearance=abc", headers["Cookie"])
            assertEquals(1, headers.named("cookie").size)
            assertEquals(1, headers.named("user-agent").size)
        }

    @Test
    fun `a saved session with a blank user agent never sends an empty one`() =
        runTest {
            val harness = HttpHarness()
            harness.sessions.save(harness.session(site, agent = "   "))

            harness.get("$site/feed", mapOf("User-Agent" to "SourceAgent/1.0"))
            harness.get("$site/other")

            assertEquals("SourceAgent/1.0", harness.transport.requests[0].headers["User-Agent"])
            assertEquals(DEVICE_AGENT, harness.transport.requests[1].headers["User-Agent"])
        }

    @Test
    fun `a source's cookie is kept when the site has no session`() =
        runTest {
            val harness = HttpHarness()

            harness.get("$site/a", mapOf("Cookie" to "mine=1"))

            assertEquals("mine=1", harness.lastHeaders()["Cookie"])
        }

    @Test
    fun `a session on another origin is not used`() =
        runTest {
            val harness = HttpHarness()
            harness.sessions.save(harness.session("https://other.example"))

            harness.get("$site/a", mapOf("Cookie" to "mine=1"))

            assertEquals("mine=1", harness.lastHeaders()["Cookie"])
            assertEquals(DEVICE_AGENT, harness.lastHeaders()["User-Agent"])
        }

    @Test
    fun `a session on the same host and another port is not used`() =
        runTest {
            val harness = HttpHarness()
            harness.sessions.save(harness.session("https://example.com:8443"))

            harness.get("$site/a")

            assertNull(harness.lastHeaders()["Cookie"])
        }

    @Test
    fun `a session past its expiry is not used`() =
        runTest {
            val harness = HttpHarness()
            harness.sessions.save(harness.session(site).copy(expiresAtEpochMillis = harness.clock.now().toEpochMilliseconds() - 1))

            harness.get("$site/a")

            assertNull(harness.lastHeaders()["Cookie"])
        }

    @Test
    fun `other headers pass through unchanged`() =
        runTest {
            val harness = HttpHarness()
            harness.sessions.save(harness.session(site, mode = ChallengeMode.CookieBridge))

            harness.get("$site/a", mapOf("Referer" to "https://example.com/", "Accept-Language" to "en"))

            val headers = harness.lastHeaders()
            assertEquals("https://example.com/", headers["Referer"])
            assertEquals("en", headers["Accept-Language"])
        }

    @Test
    fun `the identity is added to a write as well`() =
        runTest {
            val harness = HttpHarness()
            harness.sessions.save(harness.session(site))

            harness.post("$site/api", "{}")

            assertEquals("cf_clearance=abc", harness.lastHeaders()["Cookie"])
            assertEquals("SolvedAgent/2.0", harness.lastHeaders()["User-Agent"])
        }
}
