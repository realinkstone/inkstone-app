package moe.boundless.data.sources.runtime

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.sources.fakes.FakeSourceEngine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Browse and search through the client, on a fake engine. */
class InstalledSourceClientTest {
    private val unreadableSearch = AppError.Parse("Ext Source returned something the app cannot read for getSearchResults.")

    private fun page(
        vararg results: String,
        extra: String = "",
    ): String = """{"results":[${results.joinToString(",")}]$extra}"""

    @Test
    fun `a search sends the title and the feed and no paging state`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(page()) })

            h.client.search(SourceSearchQuery(title = "one piece", feed = "popular"))

            val (method, args) = h.engine.calls.single()
            assertEquals("getSearchResults", method)
            assertEquals(jsonObject("""{"title":"one piece","feed":"popular"}"""), args[0])
            assertNull(args[1])
        }

    @Test
    fun `a search without a title leaves it out`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(page()) })

            h.client.search(SourceSearchQuery(title = null))
            h.client.search(SourceSearchQuery(title = ""))

            assertEquals(
                listOf(jsonObject("""{"feed":"recent"}""")),
                h.engine.calls
                    .map { it.second[0] }
                    .distinct(),
            )
        }

    @Test
    fun `tag ids go in as id and label pairs`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(page()) })

            h.client.search(SourceSearchQuery(includedTagIds = listOf("7", "action")))

            val request =
                h.engine.calls
                    .single()
                    .second[0] as JsonObject
            assertEquals(jsonElement("""[{"id":"7","label":"7"},{"id":"action","label":"action"}]"""), request["includedTags"])
        }

    @Test
    fun `tag ids to leave out go in as excludedTags and no pair is sent when there are none`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(page()) })

            h.client.search(SourceSearchQuery(includedTagIds = listOf("action"), excludedTagIds = listOf("horror")))
            h.client.search(SourceSearchQuery(includedTagIds = listOf("action")))

            val sent = h.engine.calls.map { it.second[0] as JsonObject }
            assertEquals(jsonElement("""[{"id":"horror","label":"horror"}]"""), sent[0]["excludedTags"])
            assertEquals(null, sent[1]["excludedTags"])
        }

    @Test
    fun `a medium is sent as the name of its catalog`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(page()) })

            h.client.search(SourceSearchQuery(medium = SourceMedium.Comics))
            h.client.search(SourceSearchQuery(medium = SourceMedium.Novel))
            h.client.search(SourceSearchQuery(medium = SourceMedium.Both))
            h.client.search(SourceSearchQuery(medium = null))

            val sent = h.engine.calls.map { (it.second[0] as JsonObject)["medium"] }
            assertEquals(listOf(JsonPrimitive("comics"), JsonPrimitive("novel"), null, null), sent)
        }

    @Test
    fun `the paging state of the last page goes back to the source as an object`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(page()) })

            h.client.search(SourceSearchQuery(metadata = """{"page":2,"cursor":"abc"}"""))

            assertEquals(
                jsonObject("""{"page":2,"cursor":"abc"}"""),
                h.engine.calls
                    .single()
                    .second[1],
            )
        }

    @Test
    fun `a paging state of null is no paging state`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(page()) })

            h.client.search(SourceSearchQuery(metadata = "null"))

            assertNull(
                h.engine.calls
                    .single()
                    .second[1],
            )
        }

    @Test
    fun `a paging state that is not JSON is refused before the source is called`() =
        runTest {
            val h = ClientHarness(this)

            val result = h.client.search(SourceSearchQuery(metadata = "{page"))

            assertIs<AppError.InvalidInput>(result.error())
            assertTrue(h.engine.calls.isEmpty())
        }

    @Test
    fun `a search returns the titles and the paging state as JSON text`() =
        runTest {
            val titles = arrayOf("""{"mangaId":"a","title":"A"}""", """{"mangaId":"b","title":"B"}""")
            val h = ClientHarness(this, respond = { _, _ -> resolved(page(*titles, extra = ""","metadata":{"page":2}""")) })

            val result = h.client.search(SourceSearchQuery()).value()

            assertEquals(listOf("a", "b"), result.results.map { it.mangaId })
            assertEquals("""{"page":2}""", result.metadata)
        }

    @Test
    fun `a search without paging state returns none`() =
        runTest {
            val none = ClientHarness(this, respond = { _, _ -> resolved(page()) })
            val explicit = ClientHarness(this, respond = { _, _ -> resolved(page(extra = ""","metadata":null""")) })

            assertNull(
                none.client
                    .search(SourceSearchQuery())
                    .value()
                    .metadata,
            )
            assertNull(
                explicit.client
                    .search(SourceSearchQuery())
                    .value()
                    .metadata,
            )
        }

    @Test
    fun `a search skips the results it cannot read and keeps the rest`() =
        runTest {
            val items =
                arrayOf("""{"mangaId":"a"}""", """{"title":"no id"}""", "7", """{"mangaId":"c","tags":"bad"}""", """{"mangaId":"d"}""")
            val h = ClientHarness(this, respond = { _, _ -> resolved(page(*items)) })

            val result = h.client.search(SourceSearchQuery()).value()

            assertEquals(listOf("a", "d"), result.results.map { it.mangaId })
        }

    @Test
    fun `a search whose answer is not a page is unreadable`() =
        runTest {
            for (answer in listOf("""{"results":"nope"}""", """{"metadata":{}}""", "[]", "5")) {
                val h = ClientHarness(this, respond = { _, _ -> resolved(answer) })

                assertEquals(unreadableSearch, h.client.search(SourceSearchQuery()).error(), answer)
            }
        }

    @Test
    fun `a search that resolves nothing is unreadable`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolvedNothing() })

            assertEquals(unreadableSearch, h.client.search(SourceSearchQuery()).error())
        }

    @Test
    fun `paging state of the wrong type is unreadable`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(page(extra = ""","metadata":"cursor"""")) })

            assertEquals(unreadableSearch, h.client.search(SourceSearchQuery()).error())
        }

    @Test
    fun `a failing source call comes back as it is`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> failed("Ext Source failed: boom") })

            assertEquals(AppError.Source("Ext Source failed: boom"), h.client.search(SourceSearchQuery()).error())
        }

    @Test
    fun `a result image takes the headers known for its origin`() =
        runTest {
            val h =
                ClientHarness(
                    this,
                    respond = { _, _ -> resolved(page("""{"mangaId":"a","image":"https://CDN.example:443/a.jpg"}""")) },
                    headersByOrigin = mapOf("https://cdn.example" to mapOf("Authorization" to "Basic abc")),
                )

            val result = h.client.search(SourceSearchQuery()).value()

            assertEquals(mapOf("Authorization" to "Basic abc"), result.results.single().headers)
        }

    @Test
    fun `a result keeps the headers it declared and gains the missing ones`() =
        runTest {
            val item = """{"mangaId":"a","image":"https://cdn.example/a.jpg","referer":"https://site.example/"}"""
            val known = mapOf("Referer" to "https://other.example/", "Authorization" to "x")
            val h =
                ClientHarness(this, respond = { _, _ -> resolved(page(item)) }, headersByOrigin = mapOf("https://cdn.example" to known))

            val result = h.client.search(SourceSearchQuery()).value()

            assertEquals(mapOf("Referer" to "https://site.example/", "Authorization" to "x"), result.results.single().headers)
        }

    @Test
    fun `a result without an image or with an unusable one gets no fallback`() =
        runTest {
            val items =
                arrayOf(
                    """{"mangaId":"a"}""",
                    """{"mangaId":"b","image":"/relative.jpg"}""",
                    """{"mangaId":"c","image":"ftp://cdn.example/c.jpg"}""",
                )
            val known = mapOf("https://cdn.example" to mapOf("Authorization" to "x"))
            val h = ClientHarness(this, respond = { _, _ -> resolved(page(*items)) }, headersByOrigin = known)

            val result = h.client.search(SourceSearchQuery()).value()

            assertEquals(listOf(null, null, null), result.results.map { it.headers })
        }
}
