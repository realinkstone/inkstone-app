package moe.boundless.integration

import kotlinx.coroutines.async
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The behaviors of the Dart `js_extension_engine_test.dart`, driven through the real graph: an installed source, the
 * runtime that loads its engine, the installer that writes its settings and the stores that keep its state. The engine's own
 * tests prove each in isolation; these prove the pieces agree when a screen's contracts drive them.
 */
class EngineThroughGraphTest {
    private fun probe(feed: String) = SourceSearchQuery(feed = feed)

    private fun RealGraph.requestsToHost(host: String) = network.requests.filter { it.url.startsWith("https://$host/") }

    @Test
    fun `a disallowed host is rejected before any network call happens`() =
        flowTest { graph ->
            graph.install(EngineProbeSources.probe())
            val client = graph.client("probe")

            val error = client.search(probe("blocked.example")).error()

            val blocked = assertIs<AppError.Blocked>(error)
            assertTrue("not on this source's allowed hosts list" in blocked.message, blocked.message)
            assertTrue(graph.requestsToHost("blocked.example").isEmpty())
        }

    @Test
    fun `an allowed host is not rejected by the allowlist check`() =
        flowTest { graph ->
            graph.install(EngineProbeSources.probe())
            val client = graph.client("probe")

            val page = client.search(probe("allowed.example")).ok()

            assertTrue(page.results.isEmpty())
            assertNull(page.metadata)
            assertEquals(listOf("https://allowed.example/probe"), graph.requestsToHost("allowed.example").map { it.url })
        }

    @Test
    fun `a change the reader makes to allow all hosts applies to the very next call`() =
        flowTest { graph ->
            graph.install(EngineProbeSources.probe())
            assertIs<AppError.Blocked>(graph.client("probe").search(probe("blocked.example")).error())

            graph.installed.setAllowAllHosts("probe", true)

            graph.client("probe").search(probe("blocked.example")).ok()
            assertEquals(1, graph.requestsToHost("blocked.example").size)
        }

    @Test
    fun `a setting the reader saved reaches the source and a key never set reads as null`() =
        flowTest { graph ->
            graph.install(EngineProbeSources.settings)
            assertEquals(
                """{"serverUrl":null}""",
                graph
                    .client("settings")
                    .search(SourceSearchQuery())
                    .ok()
                    .metadata,
            )

            graph.installer.setSetting("settings", "serverUrl", "https://my-komga.example").ok()

            assertEquals(
                """{"serverUrl":"https://my-komga.example"}""",
                graph
                    .client("settings")
                    .search(SourceSearchQuery())
                    .ok()
                    .metadata,
            )
        }

    @Test
    fun `a POST with a JSON body reaches the network exactly as the source wrote it`() =
        flowTest { graph ->
            graph.network.route("https://example.com/login") { FakeHttpTransport.ok("""{"ok":true}""") }
            graph.install(EngineProbeSources.login)

            val page = graph.client("login").search(SourceSearchQuery(title = "alice")).ok()

            val request = graph.network.requestsTo("https://example.com/login").single()
            assertEquals("POST", request.method)
            assertEquals("""{"user":"alice"}""", request.body)
            assertEquals("application/json", request.header("Content-Type"))
            assertEquals("""{"status":200,"echoed":"{\"ok\":true}"}""", page.metadata)
        }

    @Test
    fun `two sources alive at once each get their own answer`() =
        flowTest { graph ->
            graph.install(EngineProbeSources.probe("probe-a", hosts = listOf("a.example")))
            graph.install(EngineProbeSources.probe("probe-b", hosts = listOf("b.example")))
            graph.network.serve("https://a.example/", "{}", status = 201)
            graph.network.serve("https://b.example/", "{}", status = 202)
            val a = graph.client("probe-a")
            val b = graph.client("probe-b")

            val first = async { a.search(probe("a.example")) }
            val second = async { b.search(probe("b.example")) }

            first.await().ok()
            second.await().ok()
            assertEquals(listOf("https://a.example/probe"), graph.requestsToHost("a.example").map { it.url })
            assertEquals(listOf("https://b.example/probe"), graph.requestsToHost("b.example").map { it.url })
        }

    @Test
    fun `crypto-js decrypts a ciphertext made by the real npm package`() =
        flowTest { graph ->
            graph.install(EngineProbeSources.crypto)
            // Made by the unbundled crypto-js package, so the bundled copy has to agree with it and not with itself.
            val ciphertext =
                "U2FsdGVkX199mT3VLF8sf3QW7cmaA92M+tBbK972hEP7pBolDYTCIAhN6f6p" +
                    "/iIFb04mrZDHYq8slb1QEYEpv5n1qGjG4Mok3XE1FjLyRKfa8B3GuSu3IqT0" +
                    "nNtXLDr1"

            val page = graph.client("crypto").search(SourceSearchQuery(title = ciphertext, feed = "test-nonce-123")).ok()

            val metadata = Json.parseToJsonElement(assertNotNull(page.metadata)).jsonObject
            assertEquals(
                """["https://cdn.example.com/p1.jpg","https://cdn.example.com/p2.jpg"]""",
                metadata.getValue("plaintext").jsonPrimitive.content,
            )
            assertEquals("5d41402abc4b2a76b9719d911017c592", metadata.getValue("md5").jsonPrimitive.content)
        }

    @Test
    fun `chapter dates are null when the source has none and the batch when it does`() =
        flowTest { graph ->
            graph.install(EngineProbeSources.withMethods("without", ""))
            graph.install(
                EngineProbeSources.withMethods(
                    "with",
                    "async getChapterDates(id) { return { dates: { 'chapter-1': 5 }, remaining: 0 }; }",
                ),
            )

            assertNull(graph.client("without").chapterDates("x").ok())

            assertEquals(ChapterDates(times = mapOf("chapter-1" to 5L), done = true), graph.client("with").chapterDates("x").ok())
        }

    @Test
    fun `state a source never stored retrieves as undefined`() =
        flowTest { graph ->
            graph.install(EngineProbeSources.state("state"))

            assertEquals(
                """{"session":null}""",
                graph
                    .client("state")
                    .search(SourceSearchQuery())
                    .ok()
                    .metadata,
            )
        }

    @Test
    fun `a value stored on one call is retrievable on a later call`() =
        flowTest { graph ->
            graph.install(EngineProbeSources.state("state"))
            val client = graph.client("state")

            client.search(SourceSearchQuery(title = "store:token-1")).ok()

            assertEquals("""{"session":"token-1"}""", client.search(SourceSearchQuery()).ok().metadata)
        }

    @Test
    fun `state persists across a fresh engine load for the same source`() =
        flowTest { graph ->
            graph.install(EngineProbeSources.state("state"))
            graph.client("state").search(SourceSearchQuery(title = "store:token-1")).ok()

            graph.runtime.invalidate("state")

            assertEquals(
                """{"session":"token-1"}""",
                graph
                    .client("state")
                    .search(SourceSearchQuery())
                    .ok()
                    .metadata,
            )
        }

    @Test
    fun `state of different sources never leaks into each other`() =
        flowTest { graph ->
            graph.install(EngineProbeSources.state("state-a"))
            graph.install(EngineProbeSources.state("state-b"))
            graph.client("state-a").search(SourceSearchQuery(title = "store:only-a")).ok()

            assertEquals(
                """{"session":"only-a"}""",
                graph
                    .client("state-a")
                    .search(SourceSearchQuery())
                    .ok()
                    .metadata,
            )
            assertEquals(
                """{"session":null}""",
                graph
                    .client("state-b")
                    .search(SourceSearchQuery())
                    .ok()
                    .metadata,
            )
        }
}
