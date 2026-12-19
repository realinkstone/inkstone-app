package moe.boundless.data.sources.integration

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * `js_extension_engine_test.dart` for the host allowlist, `App.executeInWebView` and closing an engine during a call,
 * ported to the real graph: the allowlist is the installed source's `hosts` read by the real policy, and the call goes
 * through the installer, the runtime, the engine and the HTTP client to the fake network.
 */
class SourceHostRulesTest {
    private val emptyPage = SourceSearchPage(results = emptyList(), metadata = null)

    private fun notAllowed(host: String) = "Host \"$host\" is not on this source's allowed hosts list."

    private suspend fun IntegrationEnv.installProbe(
        code: String = DartSources.probe,
        hosts: List<String> = listOf("allowed.example"),
    ) {
        install(PublishedSource(id = "test-source", code = code, name = "Test Source", hosts = hosts))
    }

    @Test
    fun `a disallowed host is rejected before any network call happens`() =
        integrationTest { env ->
            env.installProbe()

            val error = env.client("test-source").search(SourceSearchQuery(feed = "blocked.example")).error()

            assertEquals(AppError.Blocked(notAllowed("blocked.example")), error)
            assertEquals(emptyList(), env.network.requestsTo("https://blocked.example"))
        }

    @Test
    fun `an allowed host is not rejected by the allowlist check`() =
        integrationTest { env ->
            env.network.serve("https://allowed.example/probe", "{}")
            env.installProbe()

            val page = env.client("test-source").search(SourceSearchQuery(feed = "allowed.example")).ok()

            assertEquals(emptyPage, page)
            assertEquals(1, env.network.requestsTo("https://allowed.example/probe").size)
        }

    @Test
    fun `a wildcard host admits a subdomain and not the bare domain`() =
        integrationTest { env ->
            env.network.serve("https://cdn.allowed.example/probe", "{}")
            env.installProbe(hosts = listOf("*.allowed.example"))
            val client = env.client("test-source")

            assertEquals(emptyPage, client.search(SourceSearchQuery(feed = "cdn.allowed.example")).ok())
            assertEquals(
                AppError.Blocked(notAllowed("allowed.example")),
                client.search(SourceSearchQuery(feed = "allowed.example")).error(),
            )
        }

    @Test
    fun `a source with no declared hosts may reach any host`() =
        integrationTest { env ->
            env.network.serve("https://anywhere.example/probe", "{}")
            env.installProbe(hosts = emptyList())

            val page = env.client("test-source").search(SourceSearchQuery(feed = "anywhere.example")).ok()

            assertEquals(emptyPage, page)
        }

    @Test
    fun `a change the reader makes to the allowlist applies without a reload once the list has refreshed`() =
        integrationTest { env ->
            env.network.serve("https://blocked.example/probe", "{}")
            env.installProbe()
            val client = env.client("test-source")
            assertEquals(
                AppError.Blocked(notAllowed("blocked.example")),
                client.search(SourceSearchQuery(feed = "blocked.example")).error(),
            )

            env.sources.setAllowAllHosts("test-source", true)

            // The policy follows the installed list, which refreshes a moment after the write.
            val answer =
                withTimeout(5.seconds) {
                    var result = client.search(SourceSearchQuery(feed = "blocked.example"))
                    while (result is Outcome.Failure) {
                        delay(20)
                        result = client.search(SourceSearchQuery(feed = "blocked.example"))
                    }
                    result
                }
            assertEquals(emptyPage, answer.ok())
            assertEquals(1, env.runtimes.runtimes.size)
        }

    @Test
    fun `a disallowed host is rejected before any web view dispatch`() =
        integrationTest { env ->
            env.installProbe(code = DartSources.webView)

            val error = env.client("test-source").search(SourceSearchQuery(feed = "blocked.example")).error()

            assertEquals(AppError.Source("Test Source failed: ${notAllowed("blocked.example")}"), error)
            assertEquals(emptyList(), env.webView.scripts.toList())
        }

    @Test
    fun `an allowed host passes the check through to a real dispatch attempt`() =
        integrationTest { env ->
            env.installProbe(code = DartSources.webView)

            val error = env.client("test-source").search(SourceSearchQuery(feed = "allowed.example")).error()

            assertEquals(AppError.Source("Test Source failed: timed out after 50ms"), error)
            val script = env.webView.scripts.single()
            assertEquals("https://allowed.example/page", script.url)
            assertEquals("https://allowed.example/", script.baseUrl)
            assertFalse(script.runBeforePageScripts)
        }

    @Test
    fun `closing an engine during a call lets the call finish and only then releases the runtime`() =
        integrationTest { env ->
            val arrived = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            env.network.route("https://allowed.example/probe") {
                arrived.complete(Unit)
                release.await()
                FakeHttpTransport.ok("{}")
            }
            env.installProbe()
            val client = env.client("test-source")
            val inFlight = async { client.search(SourceSearchQuery(feed = "allowed.example")) }
            arrived.await()

            env.runtime.invalidate("test-source")

            assertFalse(
                env.runtimes.runtimes
                    .single()
                    .isClosed,
            )
            release.complete(Unit)
            assertEquals(emptyPage, inFlight.await().ok())
            assertTrue(
                env.runtimes.runtimes
                    .single()
                    .isClosed,
            )
        }

    @Test
    fun `a call started after the engine closed runs on a fresh engine instead of reaching a released runtime`() =
        integrationTest { env ->
            env.network.serve("https://allowed.example/probe", "{}")
            env.installProbe()
            val client = env.client("test-source")
            env.runtime.invalidate("test-source")

            val page = client.search(SourceSearchQuery(feed = "allowed.example")).ok()

            assertEquals(emptyPage, page)
            assertEquals(1, env.network.requestsTo("https://allowed.example/probe").size)
        }

    @Test
    fun `a call started after the source was removed fails and reaches nothing`() =
        integrationTest { env ->
            env.network.serve("https://allowed.example/probe", "{}")
            env.installProbe()
            val client = env.client("test-source")
            env.installer.remove("test-source").ok()

            val error = client.search(SourceSearchQuery(feed = "allowed.example")).error()

            assertEquals(AppError.NotFound("test-source is not installed."), error)
            assertEquals(emptyList(), env.network.requestsTo("https://allowed.example/probe"))
        }
}
