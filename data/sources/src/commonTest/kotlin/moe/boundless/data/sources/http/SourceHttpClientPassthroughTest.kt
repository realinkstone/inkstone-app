package moe.boundless.data.sources.http

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.data.sources.webview.ChallengeMode
import kotlin.test.Test
import kotlin.test.assertEquals

class SourceHttpClientPassthroughTest {
    private val site = "https://example.com"

    private suspend fun HttpHarness.knowPassthrough(agent: String = "Browser/9") {
        sessions.save(session(site, agent = agent, mode = ChallengeMode.WebviewPassthrough))
    }

    @Test
    fun `a GET is loaded in the web view under the session's agent`() =
        runTest {
            val harness = HttpHarness()
            harness.knowPassthrough()
            harness.solver.respond = { ChallengeResult(solved = true, html = "<html>page</html>") }

            val response = harness.get("$site/feed?page=2").success()

            assertEquals(200, response.status)
            assertEquals(emptyMap(), response.headers)
            assertEquals("<html>page</html>", response.body)
            assertEquals(listOf(ChallengeRequest("$site/feed?page=2", site, "Browser/9")), harness.solver.requests)
            assertEquals(0, harness.transport.requests.size)
        }

    @Test
    fun `a blank session agent means the device's`() =
        runTest {
            val harness = HttpHarness()
            harness.knowPassthrough(agent = " ")
            harness.solver.respond = { ChallengeResult(solved = true, html = "<html/>") }

            harness.get("$site/a")

            assertEquals(
                DEVICE_AGENT,
                harness.solver.requests
                    .single()
                    .userAgent,
            )
        }

    @Test
    fun `a POST fails with the full browser text and asks no one`() =
        runTest {
            val harness = HttpHarness()
            harness.knowPassthrough()

            val error = harness.post("$site/api").failure()

            assertEquals(
                AppError.Challenge(
                    site,
                    "example.com requires a full browser session for every request; only a plain GET can be served that way.",
                ),
                error,
            )
            assertEquals(0, harness.solver.requests.size)
            assertEquals(0, harness.transport.requests.size)
        }

    @Test
    fun `a GET with a body fails the same way`() =
        runTest {
            val harness = HttpHarness()
            harness.knowPassthrough()

            val error = harness.client.send(SourceRequest("GET", "$site/api", body = "{}")).failure()

            assertEquals(site, (error as AppError.Challenge).origin)
            assertEquals(0, harness.solver.requests.size)
        }

    @Test
    fun `a load that does not clear is a could not load error`() =
        runTest {
            val harness = HttpHarness()
            harness.knowPassthrough()

            val error = harness.get("$site/a").failure()

            assertEquals(AppError.Challenge(site, "Could not load example.com."), error)
        }

    @Test
    fun `a load that clears with no page is a could not load error`() =
        runTest {
            val harness = HttpHarness()
            harness.knowPassthrough()
            harness.solver.respond = { ChallengeResult(solved = true, html = null) }

            val error = harness.get("$site/a").failure()

            assertEquals(AppError.Challenge(site, "Could not load example.com."), error)
        }

    @Test
    fun `a successful load is cached for the next GET`() =
        runTest {
            val harness = HttpHarness()
            harness.knowPassthrough()
            harness.solver.respond = { ChallengeResult(solved = true, html = "<html>page</html>") }
            harness.get("$site/a")

            harness.get("$site/a")

            assertEquals(1, harness.solver.requests.size)
        }

    @Test
    fun `a site that is not passthrough goes to the network first`() =
        runTest {
            val harness = HttpHarness()
            harness.sessions.save(harness.session(site, mode = ChallengeMode.CookieBridge))

            harness.get("$site/a")

            assertEquals(1, harness.transport.requests.size)
            assertEquals(0, harness.solver.requests.size)
        }
}
