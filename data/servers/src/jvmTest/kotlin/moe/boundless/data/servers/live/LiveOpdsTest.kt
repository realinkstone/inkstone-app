package moe.boundless.data.servers.live

import kotlinx.serialization.json.Json
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.servers.ServerAuthKind
import moe.boundless.data.servers.ServerConfig
import moe.boundless.data.servers.ServerConnectionTester
import moe.boundless.data.servers.ServerKind
import moe.boundless.data.servers.ServerTestResult
import moe.boundless.data.sources.runtime.SourceClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val V = arrayOf("BOUNDLESS_OPDS_URL", "BOUNDLESS_OPDS_USER", "BOUNDLESS_OPDS_PASS")

/**
 * The reader's OPDS client against a real catalog. The fixture uses Komga's own OPDS 1.2 and 2.0 endpoints (a Calibre-Web image needs a
 * Calibre library and far more memory than the test machine has to spare): set BOUNDLESS_OPDS_URL to either one.
 */
class LiveOpdsTest {
    private fun rig(
        env: Map<String, String>,
        url: String = env.getValue(V[0]),
    ) = LiveRig(ServerKind.Opds, url, ServerAuthKind.Basic, env.getValue(V[1]), env.getValue(V[2]))

    private suspend fun SourceClient.section(label: String): SourceSearchPage {
        val feed = feeds.first { it.name == label }
        return search(SourceSearchQuery(feed = feed.id)).get()
    }

    private suspend fun SourceClient.title(name: String): SourceManga =
        search(SourceSearchQuery(title = name)).get().results.first { it.title == name }

    private suspend fun SourceClient.chapterList(id: String): List<SourceChapter> = chapters(id).get()

    @Test
    fun `the catalog connects over plain http to localhost and lists its sections`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            val connected = assertIs<ServerTestResult.Connected>(ServerConnectionTester().test(rig.draft, env.getValue(V[2])))
            assertTrue(connected.libraries.map { it.name }.containsAll(listOf("All series", "On Deck")), "${connected.libraries}")
            assertNotNull(connected.catalogTitle)
            assertFalse(connected.plainRemote)
        }

    @Test
    fun `a wrong password is a refused login`() =
        LiveEnv.whenSet(*V) { env ->
            val failed = assertIs<ServerTestResult.Failed>(ServerConnectionTester().test(rig(env).draft, "wrong-password"))
            assertTrue(failed.authRefused, failed.message)
        }

    @Test
    fun `a password changed after saving gives a 401`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            rig.secrets.put(rig.config.id, "rotated")
            val error = assertIs<Outcome.Failure>(rig.client().search(SourceSearchQuery(feed = "recent"))).error
            assertEquals(401, assertIs<AppError.Http>(error).status)
        }

    @Test
    fun `browse search details and chapters`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            assertEquals(20, client.section("All series").results.size)
            val found = (client.search(SourceSearchQuery(title = "Test Series")) as Outcome.Success).value.results.map { it.title }
            assertTrue("Test Series" in found, "$found")
            val series = client.title("Test Series")
            val details = (client.details(series.mangaId) as Outcome.Success).value
            assertEquals(3, details.chapterCount)
            val chapters = client.chapterList(series.mangaId)
            assertEquals(3, chapters.size)
            assertEquals(listOf(1.0, 2.0, 3.0), chapters.map { it.number })
            // Komga's series entries carry no picture link (its books do); a catalog that gives one must serve it.
            series.image?.let { assertTrue(decodes(rig.fetchAsLoader(it).bytes)) }
            val bookCover = client.chapterList(series.mangaId).first().id
            assertNotNull(bookCover)
        }

    @Test
    fun `every page of a long section is read once`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val feed = client.feeds.first { it.name == "All series" }
            val titles = ArrayList<String>()
            var cursor: String? = null
            var pages = 0
            do {
                val page = client.search(SourceSearchQuery(feed = feed.id, metadata = cursor)).get()
                titles += page.results.map { it.title }
                cursor = page.metadata
                pages++
            } while (cursor != null && pages < 10)
            println("opds all series: ${titles.size} titles in $pages pages")
            assertEquals(titles.size, titles.toSet().size, "a title came twice")
            assertTrue(titles.size >= 44, "${titles.size}")
            assertTrue(pages >= 2)
        }

    @Test
    fun `a comic streams its pictures and the same book opens as a cbz`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val series = client.title("Test Series")
            val book = client.chapterList(series.mangaId)[0]
            val formats = client.chapterList(book.id)
            println("formats of a komga comic book: ${formats.map { it.name }}")
            val streamed = formats.first { "Pages" in it.name || formats.size == 1 }
            val content = (client.chapterPages(book.id, streamed.id, false) as Outcome.Success).value
            assertEquals(4, content.pages.size)
            val picture = rig.fetchAsLoader(content.pages.first())
            assertEquals(200, picture.status)
            assertTrue(decodes(picture.bytes))
            assertTrue(content.pages.none { env.getValue(V[2]) in it })
            val file = formats.first { "CBZ" in it.name }
            val cbz = (client.chapterPages(book.id, file.id, false) as Outcome.Success).value
            val opened = (rig.books.resolve(rig.config.sourceId, book.id, file.id, assertNotNull(cbz.book)) as Outcome.Success).value
            assertEquals(4, opened.pages.size)
        }

    @Test
    fun `an epub and a pdf go through the book resolver`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val novel = client.title("Test Novel")
            assertEquals(SourceMedium.Novel, client.details(novel.mangaId).get().medium)
            val book = client.chapterList(novel.mangaId).single()
            val formats = client.chapterList(book.id)
            val epub = client.chapterPages(book.id, formats.first().id, false).get()
            val text =
                rig.books
                    .resolve(rig.config.sourceId, book.id, formats.first().id, assertNotNull(epub.book))
                    .get()
                    .text
            assertTrue(text != null && "Lorem ipsum" in text)

            val paper = client.title("Test Paper")
            val pdfBook = client.chapterList(paper.mangaId).single()
            val pdfFormat = client.chapterList(pdfBook.id).first { "PDF" in it.name }
            val pdf = client.chapterPages(pdfBook.id, pdfFormat.id, false).get()
            val pages =
                rig.books
                    .resolve(rig.config.sourceId, pdfBook.id, pdfFormat.id, assertNotNull(pdf.book))
                    .get()
                    .pages
            assertEquals(2, pages.size)
        }

    @Test
    fun `the login is never in a stored model`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val password = env.getValue(V[2])
            assertFalse(password in Json.encodeToString(ServerConfig.serializer(), rig.config))
            assertFalse("Basic" in rig.config.baseUrl)
            assertEquals(setOf("server/${rig.config.id}/secret"), rig.secretStore.values.keys)
            val client = rig.client()
            val series = client.title("Test Series")
            assertNull(series.headers)
            val encoded =
                (client.details(series.mangaId) as Outcome.Success).value.toString() + series.mangaId + client.chapterList(series.mangaId)
            assertFalse(password in encoded)
            val b64 =
                java.util.Base64
                    .getEncoder()
                    .encodeToString("${env.getValue(V[1])}:$password".toByteArray())
            assertFalse(b64 in encoded)
        }

    @Test
    fun `opds 2 works the same way`() =
        LiveEnv.whenSet(*V) { env ->
            val base = env.getValue(V[0]).substringBefore("/opds/") + "/opds/v2/catalog"
            val rig = rig(env, base)
            val connected = assertIs<ServerTestResult.Connected>(ServerConnectionTester().test(rig.draft, env.getValue(V[2])))
            println("opds 2 sections: ${connected.libraries} title ${connected.catalogTitle}")
            rig.connect()
            val client = rig.client()
            val all = client.feeds.map { it.name }
            println("opds 2 feeds: $all")
            val found = (client.search(SourceSearchQuery(title = "Test Series")) as Outcome.Success).value.results
            assertTrue(found.any { it.title == "Test Series" }, "$found")
            val series = found.first { it.title == "Test Series" }
            assertEquals(3, client.chapterList(series.mangaId).size)
        }
}
