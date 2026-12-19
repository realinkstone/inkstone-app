package moe.boundless.data.servers.live

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.BookFile
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.library.ReadMarkChange
import moe.boundless.data.servers.ServerAuthKind
import moe.boundless.data.servers.ServerConfig
import moe.boundless.data.servers.ServerConnectionTester
import moe.boundless.data.servers.ServerKind
import moe.boundless.data.servers.ServerLogin
import moe.boundless.data.servers.ServerTestResult
import moe.boundless.data.servers.kavita.KavitaApi
import moe.boundless.data.servers.kavita.KavitaSession
import moe.boundless.data.sources.runtime.SourceClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// 40 bulk series, 4 comics of the main library and the novel and the paper of the book library.
private const val TOTAL = 46

private val V = arrayOf("BOUNDLESS_KAVITA_URL", "BOUNDLESS_KAVITA_KEY", "BOUNDLESS_KAVITA_USER", "BOUNDLESS_KAVITA_PASS")

/** The reader's Kavita client against a real Kavita (0.9.1.4 in the fixture). */
class LiveKavitaTest {
    private fun rig(
        env: Map<String, String>,
        basic: Boolean = false,
    ) = if (basic) {
        LiveRig(ServerKind.Kavita, env.getValue(V[0]), ServerAuthKind.Basic, env.getValue(V[2]), env.getValue(V[3]))
    } else {
        LiveRig(ServerKind.Kavita, env.getValue(V[0]), ServerAuthKind.ApiKey, null, env.getValue(V[1]))
    }

    private suspend fun SourceClient.page(
        title: String? = null,
        feed: String = "all",
    ): SourceSearchPage = (search(SourceSearchQuery(title = title, feed = feed)) as Outcome.Success).value

    private suspend fun SourceClient.find(title: String): SourceManga = page(title).results.first { it.title == title }

    private suspend fun SourceClient.chapterList(id: String): List<SourceChapter> = (chapters(id) as Outcome.Success).value

    private fun jwtOf(
        rig: LiveRig,
        env: Map<String, String>,
    ): String {
        val body = """{"username":"${env.getValue(V[2])}","password":"${env.getValue(V[3])}"}"""
        val answer = rig.fetch(env.getValue(V[0]) + "/api/Account/login", method = "POST", body = body)
        return Json
            .parseToJsonElement(answer.bytes.decodeToString())
            .jsonObject["token"]!!
            .jsonPrimitive.content
    }

    /** The volumes of a series as Kavita lists them, read straight from the server. */
    private fun volumes(
        rig: LiveRig,
        env: Map<String, String>,
        seriesId: String,
    ): JsonArray =
        Json
            .parseToJsonElement(
                rig
                    .fetch(
                        env.getValue(V[0]) + "/api/Series/volumes?seriesId=$seriesId",
                        mapOf("Authorization" to "Bearer " + jwtOf(rig, env)),
                    ).bytes
                    .decodeToString(),
            ).jsonArray

    private fun chapterJson(
        volumes: JsonArray,
        id: String,
    ): JsonObject =
        volumes
            .flatMap { it.jsonObject["chapters"]!!.jsonArray }
            .map { it.jsonObject }
            .first { it["id"]!!.jsonPrimitive.content == id }

    @Test
    fun `a key is exchanged and the libraries are listed over plain http to localhost`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            val connected = assertIs<ServerTestResult.Connected>(ServerConnectionTester().test(rig.draft, env.getValue(V[1])))
            assertEquals(setOf("Test Lib", "Books", "Bulk"), connected.libraries.map { it.name }.toSet())
            assertFalse(connected.plainRemote)
        }

    @Test
    fun `username and password sign in too`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env, basic = true)
            assertIs<ServerTestResult.Connected>(ServerConnectionTester().test(rig.draft, env.getValue(V[3])))
            val wrong = assertIs<ServerTestResult.Failed>(ServerConnectionTester().test(rig.draft, "wrong-password"))
            assertTrue(wrong.authRefused, wrong.message)
        }

    @Test
    fun `a wrong key is a refused login`() =
        LiveEnv.whenSet(*V) { env ->
            val failed = assertIs<ServerTestResult.Failed>(ServerConnectionTester().test(rig(env).draft, "not-a-key"))
            assertTrue(failed.authRefused, failed.message)
        }

    @Test
    fun `a key rotated after saving gives a 401`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            rig.secrets.put(rig.config.id, "rotated")
            rig.sessions.forget(rig.config.id)
            val error = assertIs<Outcome.Failure>(rig.client().search(SourceSearchQuery(feed = "all"))).error
            assertEquals(401, assertIs<AppError.Http>(error).status)
        }

    @Test
    fun `a session the server no longer knows signs in again`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            rig.sessions.store(rig.config.id, KavitaSession("garbage.jwt.token", "garbage-refresh", env.getValue(V[1]), null))
            val page = rig.client().page()
            assertTrue(page.results.size >= 30)
        }

    @Test
    fun `feeds list the series and a library feed lists only its own`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val ids = rig.config.libraries.associate { it.name to it.id }
            val feeds =
                listOf(
                    "recent",
                    "updated",
                    "ondeck",
                    "all",
                    "library:" + ids.getValue("Test Lib"),
                    "library:" + ids.getValue("Books"),
                )
            for (feed in feeds) {
                assertIs<Outcome.Success<*>>(client.search(SourceSearchQuery(feed = feed)), feed)
            }
            assertEquals(30, client.page().results.size)
            assertEquals(
                setOf("Test Series", "Loose Series", "Mixed Series", "Café & Co #1 100%"),
                client
                    .page(feed = "library:" + ids.getValue("Test Lib"))
                    .results
                    .map { it.title }
                    .toSet(),
            )
            assertEquals(
                setOf("Test Novel", "Test Paper"),
                client
                    .page(feed = "library:" + ids.getValue("Books"))
                    .results
                    .map { it.title }
                    .toSet(),
            )
            assertEquals(30, client.page(feed = "recent").results.size)
            val found = client.page(title = "Test").results.map { it.title }
            assertTrue(found.containsAll(listOf("Test Series", "Test Novel", "Test Paper")), "$found")
        }

    @Test
    fun `the Pagination header says which page is the last`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val api =
                KavitaApi(rig.config.id, rig.config.baseUrl, rig.auth.transportFor(rig.config.sourceId)!!, rig.sessions) {
                    ServerLogin(ServerAuthKind.ApiKey, null, env.getValue(V[1]))
                }
            val first = (api.allSeries(0, 1, null) as Outcome.Success).value
            assertFalse(first.last)
            assertEquals(1, first.items.size)
            assertFalse((api.allSeries(TOTAL - 2, 1, null) as Outcome.Success).value.last)
            assertTrue((api.allSeries(TOTAL - 1, 1, null) as Outcome.Success).value.last)
            assertTrue((api.allSeries(0, TOTAL, null) as Outcome.Success).value.last)
            assertFalse((api.allSeries(0, TOTAL - 1, null) as Outcome.Success).value.last)
            assertTrue((api.allSeries(0, 50, null) as Outcome.Success).value.last)
            val raw =
                rig.fetch(
                    env.getValue(V[0]) + "/api/Series/all-v2?PageNumber=1&PageSize=2",
                    mapOf("Authorization" to "Bearer " + jwtOf(rig, env), "Content-Type" to "application/json"),
                    "POST",
                    """{"statements":[],"combination":1,"limitTo":0}""",
                )
            assertEquals(200, raw.status)
        }

    @Test
    fun `every page of a long feed is read once in name order`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val bulk = rig.config.libraries.first { it.name == "Bulk" }
            for (feed in listOf("library:" + bulk.id, "all")) {
                val titles = ArrayList<String>()
                var cursor: String? = null
                var pages = 0
                do {
                    val page = (client.search(SourceSearchQuery(feed = feed, metadata = cursor)) as Outcome.Success).value
                    titles += page.results.map { it.title }
                    cursor = page.metadata
                    pages++
                } while (cursor != null && pages < 10)
                assertEquals(titles.size, titles.toSet().size, "$feed repeats a title")
                assertEquals(if (feed == "all") TOTAL else 40, titles.size, feed)
                assertEquals(titles.sortedBy { it.lowercase() }, titles, "$feed order")
                assertEquals(2, pages, feed)
            }
            val recent = (client.search(SourceSearchQuery(feed = "recent")) as Outcome.Success).value
            assertNotNull(recent.metadata)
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
    fun `volumes and loose chapters come in the right order with the right numbers`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val series = client.find("Test Series")
            val details = (client.details(series.mangaId) as Outcome.Success).value
            assertEquals(3, details.chapterCount)
            assertEquals(SourceMedium.Comics, details.medium)
            val volumes = client.chapterList(series.mangaId)
            assertEquals(listOf(1.0, 2.0, 3.0), volumes.map { it.number })
            assertEquals(listOf("Volume 1", "Volume 2", "Volume 3"), volumes.map { it.name })
            assertEquals(listOf("1", "2", "3"), volumes.map { it.volume })
            val loose = client.chapterList(client.find("Loose Series").mangaId)
            assertEquals(listOf(1.0, 2.0, 10.0), loose.map { it.number })
            assertEquals(listOf("Chapter 1", "Chapter 2", "Chapter 10"), loose.map { it.name })
            assertTrue(loose.all { it.volume == null })
            val novel = client.find("Test Novel")
            assertEquals(SourceMedium.Novel, (client.details(novel.mangaId) as Outcome.Success).value.medium)
            val paper = client.find("Test Paper")
            assertEquals(1, client.chapterList(paper.mangaId).size)
        }

    @Test
    fun `volumes then loose chapters then specials in one series`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val chapters = client.chapterList(client.find("Mixed Series").mangaId)
            // Kavita lists the loose chapters first (volume -100000) and the special last (volume 100000); the reader shows volumes first.
            assertEquals(listOf(1.0, 2.0, 3.0, 9.0, 10.0, 0.0), chapters.map { it.number }, "$chapters")
            assertEquals(listOf("1", "1", "2", null, null, null), chapters.map { it.volume })
            assertEquals("Chapter 9", chapters[3].name)
            assertEquals("Mixed Series SP01 Extra", chapters.last().name)
        }

    @Test
    fun `pages are zero based and the key stays out of the stored address`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val key = env.getValue(V[1])
            val series = client.find("Test Series")
            val chapter = client.chapterList(series.mangaId)[0]
            val content = (client.chapterPages(series.mangaId, chapter.id, false) as Outcome.Success).value
            assertEquals(4, content.pages.size)
            assertTrue(content.pages.none { key in it || "apiKey" in it })
            assertTrue(content.pages.first().endsWith("&page=0"))
            val first = rig.fetchAsLoader(content.pages.first())
            val second = rig.fetchAsLoader(content.pages[1])
            val last = rig.fetchAsLoader(content.pages.last())
            for (picture in listOf(first, second, last)) {
                assertEquals(200, picture.status)
                assertTrue(looksLikePicture(picture.bytes) && decodes(picture.bytes))
            }
            assertFalse(first.bytes.contentEquals(second.bytes))
            assertFalse(second.bytes.contentEquals(last.bytes))
            val cover = rig.fetchAsLoader(assertNotNull(series.image))
            assertEquals(200, cover.status)
            assertTrue(decodes(cover.bytes))
            // What the server really does with the login on each address (the facts the design note records).
            val bearer = mapOf("Authorization" to "Bearer " + jwtOf(rig, env))
            val base = env.getValue(V[0])
            assertEquals(400, rig.fetch("$base/api/Reader/image?chapterId=${chapter.id}&page=0", bearer).status)
            assertEquals(200, rig.fetch("$base/api/Reader/image?chapterId=${chapter.id}&page=0&apiKey=$key").status)
            assertEquals(200, rig.fetch(assertNotNull(series.image), bearer).status)
            assertEquals(200, rig.fetch(assertNotNull(series.image) + "&apiKey=$key").status)
            assertEquals(401, rig.fetch(assertNotNull(series.image)).status)
            assertEquals(200, rig.fetch("$base/api/Download/chapter?chapterId=${chapter.id}", bearer).status)
            // Past the last page the server answers with the last picture.
            assertTrue(rig.fetch("$base/api/Reader/image?chapterId=${chapter.id}&page=4&apiKey=$key").bytes.contentEquals(last.bytes))
        }

    @Test
    fun `pictures load for a password login too`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env, basic = true)
            rig.connect()
            val client = rig.client()
            val series = client.find("Test Series")
            val chapter = client.chapterList(series.mangaId)[0]
            val content = (client.chapterPages(series.mangaId, chapter.id, false) as Outcome.Success).value
            val picture = rig.fetchAsLoader(content.pages.first())
            assertEquals(200, picture.status)
            assertTrue(decodes(picture.bytes))
            assertEquals(200, rig.fetchAsLoader(assertNotNull(series.image)).status)
            val novel = client.find("Test Novel")
            val book = (client.chapterPages(novel.mangaId, client.chapterList(novel.mangaId).single().id, false) as Outcome.Success).value
            assertEquals(200, rig.fetchAsLoader(assertNotNull(book.book).url).status)
        }

    @Test
    fun `an epub and a pdf and a cbz go through the book resolver`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val novel = client.find("Test Novel")
            val novelChapter = client.chapterList(novel.mangaId).single()
            val epub = (client.chapterPages(novel.mangaId, novelChapter.id, false) as Outcome.Success).value
            val text =
                (rig.books.resolve(rig.config.sourceId, novel.mangaId, novelChapter.id, assertNotNull(epub.book)) as Outcome.Success)
                    .value.text
            assertTrue(text != null && "Lorem ipsum" in text, "epub text")

            val paper = client.find("Test Paper")
            val paperChapter = client.chapterList(paper.mangaId).single()
            val pdf = (client.chapterPages(paper.mangaId, paperChapter.id, false) as Outcome.Success).value
            val pages =
                (rig.books.resolve(rig.config.sourceId, paper.mangaId, paperChapter.id, assertNotNull(pdf.book)) as Outcome.Success)
                    .value.pages
            assertEquals(2, pages.size)
            assertTrue(rig.pdf!!.lastBytes in 500..2000, "pdf bytes ${rig.pdf!!.lastBytes}")

            // A single file chapter of a comic archive is the file itself at Download/chapter.
            val series = client.find("Test Series")
            val cbz = client.chapterList(series.mangaId)[1]
            val file = BookFile(env.getValue(V[0]) + "/api/Download/chapter?chapterId=${cbz.id}", null)
            val comic = (rig.books.resolve(rig.config.sourceId, series.mangaId, cbz.id, file) as Outcome.Success).value
            assertEquals(5, comic.pages.size)
        }

    @Test
    fun `finishing a chapter pushes to the server and unread clears it`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val series = client.find("Test Series")
            val chapter = client.chapterList(series.mangaId)[2]
            val ref = SeriesRef(rig.config.sourceId, series.mangaId)
            rig.startSync()
            rig.marks.bus.emit(ReadMarkChange(ref, listOf(chapter.id), read = true, atEpochMillis = 1))
            waitFor { rig.sync.waiting() == 1 }
            rig.sync.flush()
            assertEquals(0, rig.sync.waiting())
            var json = chapterJson(volumes(rig, env, series.mangaId), chapter.id)
            assertEquals(6, json["pagesRead"]!!.jsonPrimitive.int)
            assertEquals(6, json["pages"]!!.jsonPrimitive.int)
            rig.marks.bus.emit(ReadMarkChange(ref, listOf(chapter.id), read = false, atEpochMillis = 2))
            waitFor { rig.sync.waiting() == 1 }
            rig.sync.flush()
            json = chapterJson(volumes(rig, env, series.mangaId), chapter.id)
            assertEquals(0, json["pagesRead"]!!.jsonPrimitive.int)
            assertTrue(rig.errors.entries.none { it.level == LogLevel.Warning }, "${rig.errors.entries}")
        }

    @Test
    fun `the reader page is pushed and the server keeps it`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val series = client.find("Test Series")
            val chapter = client.chapterList(series.mangaId)[1]
            // The reader is on its 3rd page of 5 (1 based).
            rig.sync.progress(ChapterRef(SeriesRef(rig.config.sourceId, series.mangaId), chapter.id), 0.6, page = 3, pageCount = 5)
            rig.sync.flush()
            val token = jwtOf(rig, env)
            val got =
                rig.fetch(
                    env.getValue(V[0]) + "/api/Reader/get-progress?chapterId=${chapter.id}",
                    mapOf("Authorization" to "Bearer $token"),
                )
            val progress = Json.parseToJsonElement(got.bytes.decodeToString()).jsonObject
            println("get-progress after reader page 3 of 5: $progress")
            assertEquals(2, progress["pageNum"]!!.jsonPrimitive.intOrNull)
            val json = chapterJson(volumes(rig, env, series.mangaId), chapter.id)
            assertEquals(2, json["pagesRead"]!!.jsonPrimitive.int)
            rig.fetch(
                env.getValue(V[0]) + "/api/Reader/mark-multiple-unread",
                mapOf("Authorization" to "Bearer $token"),
                "POST",
                """{"seriesId":${series.mangaId},"volumeIds":[],"chapterIds":[${chapter.id}]}""",
            )
        }

    @Test
    fun `a chapter finished on the server is pulled when the series opens`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val series = client.find("Test Series")
            val chapter = client.chapterList(series.mangaId)[1]
            val token = jwtOf(rig, env)
            val headers = mapOf("Authorization" to "Bearer $token")
            val marked =
                rig.fetch(
                    env.getValue(V[0]) + "/api/Reader/mark-chapter-read",
                    headers,
                    "POST",
                    """{"seriesId":${series.mangaId},"chapterId":${chapter.id}}""",
                )
            assertEquals(200, marked.status)
            rig.marks.applied.clear()
            client.chapterList(series.mangaId)
            assertEquals(
                listOf(chapter.id),
                rig.marks.applied
                    .flatMap { it.second }
                    .map { it.chapterId },
            )
            rig.fetch(
                env.getValue(V[0]) + "/api/Reader/mark-multiple-unread",
                headers,
                "POST",
                """{"seriesId":${series.mangaId},"volumeIds":[],"chapterIds":[${chapter.id}]}""",
            )
        }

    @Test
    fun `on deck and updated list the series the server says`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val loose = client.find("Loose Series")
            val chapter = client.chapterList(loose.mangaId).first()
            val headers = mapOf("Authorization" to "Bearer " + jwtOf(rig, env))
            val base = env.getValue(V[0])
            rig.fetch("$base/api/Reader/mark-chapter-read", headers, "POST", """{"seriesId":${loose.mangaId},"chapterId":${chapter.id}}""")
            try {
                val deck = client.page(feed = "ondeck").results.map { it.title }
                assertTrue("Loose Series" in deck, "on deck $deck")
                val updated = client.page(feed = "updated").results.map { it.title }
                assertTrue(updated.isNotEmpty() && updated.size <= 30, "updated $updated")
            } finally {
                rig.fetch(
                    "$base/api/Reader/mark-multiple-unread",
                    headers,
                    "POST",
                    """{"seriesId":${loose.mangaId},"volumeIds":[],"chapterIds":[${chapter.id}]}""",
                )
            }
        }

    @Test
    fun `many pictures at once sign in once and all load`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            rig.connect()
            val client = rig.client()
            val series = client.find("Test Series")
            val chapter = client.chapterList(series.mangaId).last()
            val pages = (client.chapterPages(series.mangaId, chapter.id, false) as Outcome.Success).value.pages
            rig.sessions.forget(rig.config.id)
            val statuses =
                coroutineScope {
                    (1..40)
                        .map { n -> async(Dispatchers.IO) { rig.fetchAsLoader(pages[n % pages.size]).status } }
                        .map { it.await() }
                }
            assertEquals(setOf(200), statuses.toSet())
        }

    @Test
    fun `the refresh endpoint answers the shape the client reads`() =
        LiveEnv.whenSet(*V) { env ->
            val rig = rig(env)
            val base = env.getValue(V[0])
            val signIn = rig.fetch("$base/api/Plugin/authenticate?apiKey=${env.getValue(V[1])}&pluginName=Boundless", method = "POST")
            assertEquals(200, signIn.status)
            val user = Json.parseToJsonElement(signIn.bytes.decodeToString()).jsonObject
            val access = user["token"]!!.jsonPrimitive.content
            val refresh = user["refreshToken"]!!.jsonPrimitive.content
            val body = """{"token":"$access","refreshToken":"$refresh"}"""
            val refreshed = rig.fetch("$base/api/Account/refresh-token", method = "POST", body = body)
            assertEquals(200, refreshed.status)
            val tokens = Json.parseToJsonElement(refreshed.bytes.decodeToString()).jsonObject
            assertTrue(tokens["token"]!!.jsonPrimitive.content.count { it == '.' } == 2)
            assertTrue(tokens["refreshToken"]!!.jsonPrimitive.content.isNotBlank())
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
            val novel = client.find("Test Novel")
            val book = (client.chapterPages(novel.mangaId, client.chapterList(novel.mangaId).single().id, false) as Outcome.Success).value
            assertFalse(key in book.toString())
        }
}
