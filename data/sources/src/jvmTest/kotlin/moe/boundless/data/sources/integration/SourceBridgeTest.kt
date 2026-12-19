package moe.boundless.data.sources.integration

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.core.testing.FakeHttpTransport
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * The rest of `js_extension_engine_test.dart` that is about what a source can use: the request bridge with its method,
 * body and headers, two engines alive at once, the bundled crypto library and the optional chapter dates. Settings and
 * state have their own file.
 */
class SourceBridgeTest {
    private fun SourceSearchPage.metadataObject(): JsonObject = Json.parseToJsonElement(assertNotNull(metadata)).jsonObject

    private fun SourceSearchPage.status(): Int = metadataObject().getValue("status").jsonPrimitive.int

    @Test
    fun `a post with a JSON body and a header reaches the transport as the source wrote it`() =
        integrationTest { env ->
            env.network.serve("https://example.com/login", """{"ok":true}""")
            env.install(PublishedSource(id = "test-source", code = DartSources.login, name = "Test Source"))

            val page = env.client("test-source").search(SourceSearchQuery(title = "alice")).ok()

            val request = env.network.requestsTo("https://example.com/login").single()
            assertEquals("POST", request.method)
            assertEquals("""{"user":"alice"}""", request.body)
            assertEquals("application/json", request.header("Content-Type"))
            assertEquals(
                buildJsonObject {
                    put("status", 200)
                    put("echoed", """{"ok":true}""")
                },
                page.metadataObject(),
            )
        }

    @Test
    fun `two engines alive at once both get the answer to their own request`() =
        integrationTest { env ->
            val arrivals = AtomicInteger()
            val bothAsked = CompletableDeferred<Unit>()

            // Neither request is answered until both have arrived, so the two engines are really in flight together.
            fun answer(status: Int): suspend (TransportRequest) -> Outcome<TransportResponse> =
                {
                    if (arrivals.incrementAndGet() == 2) bothAsked.complete(Unit)
                    bothAsked.await()
                    FakeHttpTransport.ok("{}", status = status)
                }
            env.network.route("https://a.example/probe", answer(201))
            env.network.route("https://b.example/probe", answer(202))
            env.install(PublishedSource(id = "concurrent-a", code = DartSources.statusProbe, name = "A"))
            env.install(PublishedSource(id = "concurrent-b", code = DartSources.statusProbe, name = "B"))
            val a = env.client("concurrent-a")
            val b = env.client("concurrent-b")

            val first = async { a.search(SourceSearchQuery(feed = "a.example")) }
            val second = async { b.search(SourceSearchQuery(feed = "b.example")) }

            assertEquals(201, first.await().ok().status())
            assertEquals(202, second.await().ok().status())
            assertEquals(listOf("https://a.example/probe"), env.network.requestsTo("https://a.example").map { it.url })
            assertEquals(2, env.runtimes.runtimes.size)
        }

    @Test
    fun `the bundled crypto library decrypts what the unbundled one encrypted and hashes a known vector`() =
        integrationTest { env ->
            env.install(PublishedSource(id = "cryptojs-test-source", code = DartSources.cryptoJs, name = "Crypto"))

            val metadata =
                env
                    .client("cryptojs-test-source")
                    .search(SourceSearchQuery())
                    .ok()
                    .metadataObject()

            assertEquals(
                """["https://cdn.example.com/p1.jpg","https://cdn.example.com/p2.jpg"]""",
                metadata.getValue("plaintext").jsonPrimitive.content,
            )
            assertEquals("5d41402abc4b2a76b9719d911017c592", metadata.getValue("md5").jsonPrimitive.content)
        }

    @Test
    fun `chapter dates are null when the source has none`() =
        integrationTest { env ->
            env.install(PublishedSource(id = "dates-source", code = DartSources.withMethods(""), name = "Dates"))

            assertNull(env.client("dates-source").chapterDates("x").ok())
        }

    @Test
    fun `chapter dates return the batch of the source`() =
        integrationTest { env ->
            val extra = "async getChapterDates(id) { return { dates: { 'chapter-1': 5 }, remaining: 0 }; }"
            env.install(PublishedSource(id = "dates-source", code = DartSources.withMethods(extra), name = "Dates"))

            val dates = env.client("dates-source").chapterDates("x").ok()

            assertEquals(mapOf("chapter-1" to 5L), dates?.times)
            assertEquals(true, dates?.done)
        }
}
