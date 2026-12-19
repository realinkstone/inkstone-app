package moe.boundless.data.sources.integration

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.data.sources.webview.SourceSessions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A site behind a Cloudflare check, through the HTTP client, the coordinator, the session store and the browser host. */
class SourceLifecycleChallengeTest {
    private val sample = SampleSource.ID
    private val api = SampleSource.API

    /** The site refuses every list request until the request carries the clearance cookie the browser earned. */
    private fun IntegrationEnv.guardTheList() {
        SampleSource.serve(network)
        network.route("$api/series") { request ->
            if (request.header("Cookie")?.contains("cf_clearance") == true) {
                SampleSource.respond(request)
            } else {
                FakeHttpTransport.ok(
                    "<html><head><title>Just a moment...</title></head></html>",
                    status = 403,
                    headers = mapOf("cf-mitigated" to "challenge"),
                )
            }
        }
        webView.challengeResult = webView.challengeResult.copy(cookieHeader = "cf_clearance=earned")
    }

    @Test
    fun `a security check is cleared in the browser and the call goes on with the clearance`() =
        integrationTest { env ->
            env.guardTheList()
            env.install(SampleSource.published)

            val page = env.client(sample).search(SourceSearchQuery()).ok()

            assertEquals(listOf("berserk", "vagabond"), page.results.map { it.mangaId })
            assertEquals(
                listOf(
                    ChallengeRequest(
                        url = "$api/series?feed=recent&page=1",
                        origin = api,
                        userAgent = env.webView.userAgent,
                        mayOpenBrowser = false,
                    ),
                ),
                env.webView.challenges.toList(),
            )
            val sent = env.network.requestsTo("$api/series")
            assertEquals(listOf(null, "cf_clearance=earned"), sent.map { it.header("Cookie") })
        }

    @Test
    fun `the cleared site is remembered so the next call does not ask the browser again`() =
        integrationTest { env ->
            env.guardTheList()
            env.install(SampleSource.published)
            val client = env.client(sample)
            client.search(SourceSearchQuery()).ok()

            client.search(SourceSearchQuery(feed = "popular")).ok()

            assertEquals(1, env.webView.challenges.size)
            assertEquals(
                "cf_clearance=earned",
                env.network
                    .requestsTo("$api/series")
                    .last()
                    .header("Cookie"),
            )
            assertTrue(
                env.koin
                    .get<SourceSessions>()
                    .hasSession("$api/")
                    .first(),
            )
        }

    @Test
    fun `clearing saved logins and browser data forgets the clearance and asks the browser to clear itself`() =
        integrationTest { env ->
            env.guardTheList()
            env.install(SampleSource.published)
            env.client(sample).search(SourceSearchQuery()).ok()
            val sessions = env.koin.get<SourceSessions>()

            sessions.forgetAll().ok()

            assertFalse(sessions.hasSession("$api/").first())
            assertEquals(1, env.webView.clears.size)
        }
}
