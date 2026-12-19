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

/** The feeds of a source and the details of a title through the client, on a fake engine. */
class InstalledSourceClientDetailsTest {
    @Test
    fun `the feeds are the ones the engine read at load`() =
        runTest {
            val h = ClientHarness(this)
            assertEquals(emptyList(), h.client.feeds)
            assertEquals("ext", h.client.sourceId)

            val declared = listOf(SourceFeed("trending", "Trending"))
            val client =
                InstalledSourceClient(
                    FakeSourceEngine(feeds = declared),
                    "Ext Source",
                    FakeChapterContentCache(),
                    h.log,
                    h.background,
                )
            assertEquals(declared, client.feeds)
        }

    @Test
    fun `details unwraps the info and fills a missing id from the argument`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved("""{"mangaInfo":{"title":"T","tags":["a"]}}""") })

            val manga = h.client.details("m-9").value()

            assertEquals("m-9", manga.mangaId)
            assertEquals("T", manga.title)
            val (method, args) = h.engine.calls.single()
            assertEquals("getMangaDetails", method)
            assertEquals(listOf(JsonPrimitive("m-9")), args)
        }

    @Test
    fun `details trusts an id the source sends over the argument`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved("""{"mangaInfo":{"mangaId":"own","title":"T"}}""") })

            assertEquals(
                "own",
                h.client
                    .details("m-9")
                    .value()
                    .mangaId,
            )
        }

    @Test
    fun `details with a null id takes the argument and not the word null`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved("""{"mangaInfo":{"mangaId":null,"title":"T"}}""") })

            assertEquals(
                "m-9",
                h.client
                    .details("m-9")
                    .value()
                    .mangaId,
            )
        }

    @Test
    fun `details takes the headers known for the cover origin`() =
        runTest {
            val h =
                ClientHarness(
                    this,
                    respond = { _, _ -> resolved("""{"mangaInfo":{"image":"https://cdn.example/c.jpg"}}""") },
                    headersByOrigin = mapOf("https://cdn.example" to mapOf("Authorization" to "x")),
                )

            assertEquals(
                mapOf("Authorization" to "x"),
                h.client
                    .details("m")
                    .value()
                    .headers,
            )
        }

    @Test
    fun `details that are not readable are a parse failure`() =
        runTest {
            val unreadable = AppError.Parse("Ext Source returned something the app cannot read for getMangaDetails.")
            for (answer in listOf("""{"other":{}}""", """{"mangaInfo":"x"}""", """{"mangaInfo":{"title":5}}""", "[]")) {
                val h = ClientHarness(this, respond = { _, _ -> resolved(answer) })

                assertEquals(unreadable, h.client.details("m").error(), answer)
            }
            val nothing = ClientHarness(this, respond = { _, _ -> resolvedNothing() })
            assertEquals(unreadable, nothing.client.details("m").error())
        }

    @Test
    fun `details that fail come back as they are`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> failed("down") })

            assertEquals(AppError.Source("down"), h.client.details("m").error())
        }
}
