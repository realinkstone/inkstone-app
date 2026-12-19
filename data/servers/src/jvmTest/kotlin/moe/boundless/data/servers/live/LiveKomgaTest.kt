package moe.boundless.data.servers.live

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.network.TransportRequest
import moe.boundless.data.library.ReadMarkChange
import moe.boundless.data.servers.ServerAuthKind
import moe.boundless.data.servers.ServerConfig
import moe.boundless.data.servers.ServerConnectionTester
import moe.boundless.data.servers.ServerDraft
import moe.boundless.data.servers.ServerKind
import moe.boundless.data.servers.ServerLogin
import moe.boundless.data.servers.ServerTestResult
import moe.boundless.data.servers.ServerTransport
import moe.boundless.data.servers.TlsMode
import moe.boundless.data.servers.createServerClient
import moe.boundless.data.servers.komga.KomgaApi
import moe.boundless.data.sources.runtime.SourceClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val V = arrayOf("BOUNDLESS_KOMGA_URL", "BOUNDLESS_KOMGA_KEY", "BOUNDLESS_KOMGA_USER", "BOUNDLESS_KOMGA_PASS")

/** The reader's Komga client against a real Komga (see docs/design/servers.md for the fixture). */
class LiveKomgaTest {
    private fun rig(
        env: Map<String, String>,
        basic: Boolean = false,
    ) = if (basic) {
        LiveRig(ServerKind.Komga, env.getValue(V[0]), ServerAuthKind.Basic, env.getValue(V[2]), env.getValue(V[3]))
    } else {
        LiveRig(ServerKind.Komga, env.getValue(V[0]), ServerAuthKind.ApiKey, null, env.getValue(V[1]))
    }

    private suspend fun SourceClient.find(title: String): SourceManga {
        val found = assertIs<Outcome.Success<*>>(search(SourceSearchQuery(title = title))).value

        @Suppress("UNCHECKED_CAST")
        val page = found as moe.boundless.core.model.SourceSearchPage
        return page.results.first { it.title == title }
    }

    private suspend fun SourceClient.chapterList(id: String): List<SourceChapter> = (chapters(id) as Outcome.Success).value

    private fun book(
        rig: LiveRig,
        id: String,
        key: String,
    ): JsonObject =
        Json
            .parseToJsonElement(
                rig.fetch("${rig.config.baseUrl}/api/v1/books/$id", mapOf("X-API-Key" to key)).bytes.decodeToString(),
            ).jsonObject

    @Test
    fun `a good key connects and lists the library over plain http to localhost`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            val result = ServerConnectionTester().test(rig.draft, env.getValue(V[1]))
            val connected = assertIs<ServerTestResult.Connected>(result)
            assertEquals(setOf("Test Lib", "Bulk"), connected.libraries.map { it.name }.toSet())
            assertFalse(connected.plainRemote)
            assertTrue(env.getValue(V[0]).startsWith("http://"))
        }

    @Test
    fun `username and password connect too`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env, basic = true)
            assertIs<ServerTestResult.Connected>(ServerConnectionTester().test(rig.draft, env.getValue(V[3])))
        }

    @Test
    fun `a wrong key is a refused login with the auth flag`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            val failed = assertIs<ServerTestResult.Failed>(ServerConnectionTester().test(rig.draft, "not-a-key"))
            assertTrue(failed.authRefused, failed.message)
            val wrongPassword =
                ServerConnectionTester().test(rig(env, basic = true).draft, "wrong-password")
            assertTrue(assertIs<ServerTestResult.Failed>(wrongPassword).authRefused)
        }

    @Test
    fun `a wrong key on a saved server gives a 401 not a crash`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            rig.secrets.put(rig.config.id, "rotated")
            val answer = rig.client().search(SourceSearchQuery(feed = "all"))
            val error = assertIs<Outcome.Failure>(answer).error
            assertEquals(401, assertIs<AppError.Http>(error).status)
        }

    @Test
    fun `feeds search details and chapters`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            for (feed in listOf(
                "recent",
                "new",
                "updated",
                "all",
                "library:" +
                    rig.config.libraries
                        .first { it.name == "Test Lib" }
                        .id,
            )) {
                val page = (client.search(SourceSearchQuery(feed = feed)) as Outcome.Success).value
                // A fresh library has nothing in Updated: Komga lists only series changed after they were added.
                if (feed != "updated") assertTrue(page.results.size >= 3, "feed $feed has ${page.results.size}")
                if (feed.startsWith("library:")) assertNull(page.metadata, "feed $feed has one page")
            }
            val deck = (client.search(SourceSearchQuery(feed = "ondeck")) as Outcome.Success).value
            assertNotNull(deck)
            val series = client.find("Test Series")
            assertTrue(assertNotNull(series.image).startsWith(env.getValue(V[0])))
            val details = (client.details(series.mangaId) as Outcome.Success).value
            assertEquals(3, details.chapterCount)
            assertEquals(SourceMedium.Comics, details.medium)
            val chapters = client.chapterList(series.mangaId)
            assertEquals(listOf(1.0, 2.0, 3.0), chapters.map { it.number })
            val novel = client.find("Test Novel")
            assertEquals(SourceMedium.Novel, (client.details(novel.mangaId) as Outcome.Success).value.medium)
            val both = (client.search(SourceSearchQuery(title = "Test", feed = "all")) as Outcome.Success).value
            assertTrue(both.results.map { it.title }.containsAll(listOf("Test Series", "Test Novel", "Test Paper")))
        }

    @Test
    fun `every page of a long feed and of a long search is read once`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val bulk = rig.config.libraries.first { it.name == "Bulk" }
            val walks = listOf(SourceSearchQuery(feed = "library:" + bulk.id), SourceSearchQuery(title = "Bulk", feed = "all"))
            for (first in walks) {
                val titles = ArrayList<String>()
                var cursor: String? = null
                var pages = 0
                do {
                    val page = (client.search(first.copy(metadata = cursor)) as Outcome.Success).value
                    titles += page.results.map { it.title }
                    cursor = page.metadata
                    pages++
                } while (cursor != null && pages < 10)
                assertEquals(40, titles.size, "$first")
                assertEquals(40, titles.toSet().size, "$first repeats a title")
                assertEquals(titles.sortedBy { it.lowercase() }, titles, "$first order")
                assertEquals(2, pages, "$first")
            }
            val deck = (client.search(SourceSearchQuery(feed = "ondeck")) as Outcome.Success).value
            assertNull(deck.metadata)
        }

    @Test
    fun `a title with an ampersand a hash and a percent sign is found and read`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val name = "Café & Co #1 100%"
            val series = client.find(name)
            assertEquals(1, (client.details(series.mangaId) as Outcome.Success).value.chapterCount)
            val chapter = client.chapterList(series.mangaId).single()
            val content = (client.chapterPages(series.mangaId, chapter.id, false) as Outcome.Success).value
            assertEquals(2, content.pages.size)
            assertTrue(decodes(rig.fetchAsLoader(content.pages.first()).bytes))
        }

    @Test
    fun `pages count and the first picture decode and covers load`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val series = client.find("Test Series")
            val chapters = client.chapterList(series.mangaId)
            val content = (client.chapterPages(series.mangaId, chapters[0].id, false) as Outcome.Success).value
            assertEquals(4, content.pages.size)
            val first = rig.fetchAsLoader(content.pages.first())
            assertEquals(200, first.status)
            assertTrue(looksLikePicture(first.bytes) && decodes(first.bytes))
            val last = rig.fetchAsLoader(content.pages.last())
            assertTrue(decodes(last.bytes))
            assertFalse(first.bytes.contentEquals(last.bytes))
            val cover = rig.fetchAsLoader(assertNotNull(series.image))
            assertEquals(200, cover.status)
            assertTrue(decodes(cover.bytes))
            // A picture address of the server without the login is refused: the login is not in the address.
            assertEquals(401, rig.fetch(content.pages.first()).status)
        }

    @Test
    fun `pages a phone cannot show are converted by the server`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val series = client.find("Odd Formats")
            val chapter = client.chapterList(series.mangaId).single()
            val content = (client.chapterPages(series.mangaId, chapter.id, false) as Outcome.Success).value
            assertEquals(3, content.pages.size)
            for (page in content.pages) {
                val picture = rig.fetchAsLoader(page)
                assertEquals(200, picture.status, page)
                assertTrue(decodes(picture.bytes), page)
            }
            println("odd format page urls: ${content.pages}")
        }

    @Test
    fun `an epub and a pdf go through the book resolver and a cbz becomes its pictures`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()

            fun bookOf(content: ChapterContent) = assertNotNull(content.book)

            val novel = client.find("Test Novel")
            val novelChapter = client.chapterList(novel.mangaId).single()
            val epub = (client.chapterPages(novel.mangaId, novelChapter.id, false) as Outcome.Success).value
            val text =
                (rig.books.resolve(rig.config.sourceId, novel.mangaId, novelChapter.id, bookOf(epub)) as Outcome.Success).value.text
            assertTrue(text != null && "Lorem ipsum" in text, "epub text")

            val paper = client.find("Test Paper")
            val paperChapter = client.chapterList(paper.mangaId).single()
            val pdf = (client.chapterPages(paper.mangaId, paperChapter.id, false) as Outcome.Success).value
            val pages = (rig.books.resolve(rig.config.sourceId, paper.mangaId, paperChapter.id, bookOf(pdf)) as Outcome.Success).value.pages
            assertEquals(2, pages.size)
            assertTrue(rig.pdf!!.lastBytes in 500..2000, "pdf bytes ${rig.pdf!!.lastBytes}")

            val series = client.find("Test Series")
            val cbz = client.chapterList(series.mangaId)[1]
            val file =
                moe.boundless.core.model
                    .BookFile(env.getValue(V[0]) + "/api/v1/books/${cbz.id}/file", null)
            val comic = (rig.books.resolve(rig.config.sourceId, series.mangaId, cbz.id, file) as Outcome.Success).value
            assertEquals(5, comic.pages.size)

            // A book from another origin never carries the login.
            val stray =
                moe.boundless.core.model
                    .BookFile("http://127.0.0.1:1/file", null)
            assertIs<Outcome.Failure>(rig.books.resolve(rig.config.sourceId, series.mangaId, "stray", stray))
        }

    @Test
    fun `the response size cap stops a real download`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val transport = rig.auth.transportFor(rig.config.sourceId)!!
            val client = rig.client()
            val series = client.find("Test Series")
            val chapter = client.chapterList(series.mangaId).first()
            val url = env.getValue(V[0]) + "/api/v1/books/${chapter.id}/file"
            val headers = rig.auth.headersFor(rig.config.sourceId, url)!!
            val capped = transport.execute(TransportRequest("GET", url, headers, maxBodyBytes = 100))
            assertIs<Outcome.Failure>(capped)
            val whole = transport.execute(TransportRequest("GET", url, headers, maxBodyBytes = 1_000_000))
            assertTrue((whole as Outcome.Success).value.body.size > 1000)
        }

    @Test
    fun `finishing a chapter pushes to the server and unread clears it`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val key = env.getValue(V[1])
            val series = client.find("Test Series")
            val chapter = client.chapterList(series.mangaId)[2]
            val ref = SeriesRef(rig.config.sourceId, series.mangaId)
            rig.startSync()
            rig.marks.bus.emit(ReadMarkChange(ref, listOf(chapter.id), read = true, atEpochMillis = 1))
            waitFor { rig.sync.waiting() == 1 }
            rig.sync.flush()
            assertEquals(0, rig.sync.waiting())
            assertEquals(
                true,
                book(rig, chapter.id, key)["readProgress"]
                    ?.jsonObject
                    ?.get("completed")
                    ?.jsonPrimitive
                    ?.booleanOrNull,
            )
            rig.marks.bus.emit(ReadMarkChange(ref, listOf(chapter.id), read = false, atEpochMillis = 2))
            waitFor { rig.sync.waiting() == 1 }
            rig.sync.flush()
            assertEquals("null", book(rig, chapter.id, key)["readProgress"].toString())
            assertTrue(rig.errors.entries.none { it.level == moe.boundless.core.common.LogLevel.Warning }, "no warnings")
        }

    @Test
    fun `the reader page is pushed and read back`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val key = env.getValue(V[1])
            val series = client.find("Test Series")
            val chapter = client.chapterList(series.mangaId)[0]
            rig.sync.progress(ChapterRef(SeriesRef(rig.config.sourceId, series.mangaId), chapter.id), 0.5, page = 2, pageCount = 4)
            rig.sync.flush()
            val progress = book(rig, chapter.id, key)["readProgress"]?.jsonObject
            assertEquals(2, progress?.get("page")?.jsonPrimitive?.intOrNull)
            assertEquals(false, progress?.get("completed")?.jsonPrimitive?.booleanOrNull)
            val api =
                KomgaApi(env.getValue(V[0]), rig.auth.transportFor(rig.config.sourceId)!!) { ServerLogin(ServerAuthKind.ApiKey, null, key) }
            assertIs<Outcome.Success<*>>(api.clearProgress(chapter.id))
        }

    @Test
    fun `a book finished on the server is pulled when the series opens`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val key = env.getValue(V[1])
            val series = client.find("Test Series")
            val chapter = client.chapterList(series.mangaId)[1]
            val headers = mapOf("X-API-Key" to key)
            val patch =
                rig.fetch(
                    "${rig.config.baseUrl}/api/v1/books/${chapter.id}/read-progress",
                    headers,
                    "PATCH",
                    """{"completed":true}""",
                )
            assertEquals(204, patch.status)
            rig.marks.applied.clear()
            client.chapterList(series.mangaId)
            val marks = rig.marks.applied.flatMap { it.second }
            assertEquals(listOf(chapter.id), marks.map { it.chapterId }, "pulled $marks")
            rig.fetch("${rig.config.baseUrl}/api/v1/books/${chapter.id}/read-progress", headers, "DELETE")
        }

    @Test
    fun `the login is never in a stored model`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val key = env.getValue(V[1])
            val saved = Json.encodeToString(ServerConfig.serializer(), rig.config)
            assertFalse(key in saved)
            assertEquals(setOf("server/${rig.config.id}/secret"), rig.secretStore.values.keys)
            val client = rig.client()
            val series = client.find("Test Series")
            val details = (client.details(series.mangaId) as Outcome.Success).value
            assertNull(details.headers)
            assertFalse(key in details.toString())
            val chapters = client.chapterList(series.mangaId)
            assertFalse(key in chapters.toString())
            val content = (client.chapterPages(series.mangaId, chapters[0].id, false) as Outcome.Success).value
            assertFalse(key in content.toString())
            assertNull(content.headers)
        }
}

internal suspend fun waitFor(
    timeoutMillis: Long = 5_000,
    check: suspend () -> Boolean,
) {
    val end = System.currentTimeMillis() + timeoutMillis
    while (!check()) {
        if (System.currentTimeMillis() > end) error("timed out")
        kotlinx.coroutines.delay(25)
    }
}
