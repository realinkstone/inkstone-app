package moe.boundless.data.servers.kavita

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.data.servers.ServerAuthKind
import moe.boundless.data.servers.ServerLibrary
import moe.boundless.data.servers.ServerLogin
import moe.boundless.data.servers.sync.FinishedBook
import moe.boundless.data.servers.sync.FinishedSeen
import okio.ByteString.Companion.encodeUtf8
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal const val KAVITA_BASE = "http://192.168.1.20:5000"

/** A JWT whose payload says it ends at [exp] (seconds). The signature is not checked by the reader. */
internal fun jwt(exp: Long): String = "e30." + """{"exp":$exp}""".encodeUtf8().base64Url().trimEnd('=') + ".sig"

internal const val FAR = 4_102_444_800L

internal fun userJson(
    token: String = jwt(FAR),
    refresh: String = "R1",
    apiKey: String = "",
) = """{"token":"$token","refreshToken":"$refresh","apiKey":"$apiKey","username":"ann"}"""

class KavitaSourceClientTest {
    private val series = """{"id":7,"name":"One Piece","libraryId":3,"format":1,"pages":900}"""
    private val metadata =
        """{"summary":"Pirates","genres":[{"title":"Action"}],"tags":[{"title":"Sea"}],"writers":[{"name":"Oda"}],"publishers":[{"name":"Shueisha"}],"ageRating":12,"publicationStatus":2}"""

    private val volumes =
        """[
        {"id":10,"number":1,"minNumber":1,"name":"1","chapters":[{"id":101,"number":"-100000","minNumber":-100000,"pages":180,"pagesRead":0,"range":"v01","files":[{"format":1,"pages":180}],"createdUtc":"2024-01-02T03:04:05"}]},
        {"id":11,"number":2,"minNumber":2,"name":"2","chapters":[
          {"id":112,"number":"6","minNumber":6,"pages":20,"pagesRead":3,"range":"6","files":[{"format":1}]},
          {"id":111,"number":"5","minNumber":5,"pages":20,"pagesRead":20,"range":"5","files":[{"format":1}],"lastReadingProgressUtc":"2024-05-06T07:08:09Z","releaseDate":"2020-01-02T00:00:00"}]},
        {"id":12,"number":-100000,"minNumber":-100000,"name":"Chapters","chapters":[
          {"id":122,"number":"31","minNumber":31,"pages":9,"range":"31","files":[{"format":1}]},
          {"id":121,"number":"30","minNumber":30,"pages":9,"range":"30","titleName":"Thirty","files":[{"format":1}]}]},
        {"id":13,"number":100000,"minNumber":100000,"name":"Specials","chapters":[{"id":131,"number":"-100000","minNumber":-100000,"isSpecial":true,"pages":4,"title":"Omake","range":"Omake","files":[{"format":1}]}]}
        ]"""

    private val login = ServerLogin(ServerAuthKind.ApiKey, null, "KEY")

    private class Server(
        val handler: (TransportRequest) -> Outcome<TransportResponse>,
    ) {
        val sessions = KavitaSessions()
        val transport = FakeHttpTransport { handler(it) }

        fun api(
            login: ServerLogin?,
            nowMillis: Long = 1_700_000_000_000L,
        ) = KavitaApi("k1", KAVITA_BASE, transport, sessions, FixedClock(nowMillis)) { login }
    }

    private class FixedClock(
        private val millis: Long,
    ) : kotlin.time.Clock {
        override fun now() = kotlin.time.Instant.fromEpochMilliseconds(millis)
    }

    private fun route(
        extra: (TransportRequest) -> Outcome<TransportResponse>? = { null },
    ): (TransportRequest) -> Outcome<TransportResponse> =
        { request ->
            extra(request) ?: run {
                val url = request.url
                when {
                    "/api/Plugin/authenticate" in url -> {
                        FakeHttpTransport.ok(userJson())
                    }

                    "/api/Series/volumes" in url -> {
                        FakeHttpTransport.ok(volumes)
                    }

                    "/api/Series/metadata" in url -> {
                        FakeHttpTransport.ok(metadata)
                    }

                    "/api/Series/7" in url -> {
                        FakeHttpTransport.ok(series)
                    }

                    "/api/Library/libraries" in url -> {
                        FakeHttpTransport.ok("""[{"id":3,"name":"Manga"},{"id":4,"name":"Books"}]""")
                    }

                    else -> {
                        FakeHttpTransport.ok(
                            "[$series]",
                            headers =
                                mapOf("Pagination" to """{"currentPage":1,"itemsPerPage":30,"totalItems":31,"totalPages":2}"""),
                        )
                    }
                }
            }
        }

    private fun client(
        server: Server,
        libraries: List<ServerLibrary> = emptyList(),
        seen: FinishedSeen? = null,
    ) = KavitaSourceClient("server:k1", server.api(login), libraries, seen)

    @Test
    fun `an api key is exchanged for a token once and the token goes as a bearer header`() =
        runTest {
            val server = Server(route())
            val client = client(server)
            client.search(SourceSearchQuery())
            client.search(SourceSearchQuery(feed = "all"))
            val sign = server.transport.requests.filter { "/api/Plugin/authenticate" in it.url }
            assertEquals(1, sign.size)
            assertEquals("POST", sign.single().method)
            assertTrue("apiKey=KEY" in sign.single().url && "pluginName=Boundless" in sign.single().url)
            val calls = server.transport.requests.filter { "/api/Series/" in it.url }
            assertEquals(2, calls.size)
            assertTrue(calls.all { it.headers["Authorization"] == "Bearer ${jwt(FAR)}" })
            assertTrue(calls.none { "KEY" in it.url })
        }

    @Test
    fun `a name and password sign in with the account login and the body carries them`() =
        runTest {
            val server =
                Server(
                    route {
                        if ("/api/Account/login" in it.url) FakeHttpTransport.ok(userJson(apiKey = "LEGACY")) else null
                    },
                )
            val api = server.api(ServerLogin(ServerAuthKind.Basic, "ann", "pw"))
            assertIs<Outcome.Success<*>>(api.libraries())
            val sign = server.transport.requests.first()
            assertTrue(sign.url.endsWith("/api/Account/login"))
            assertEquals("""{"username":"ann","password":"pw"}""", sign.body)
            assertFalse("pw" in sign.url)
            assertEquals("LEGACY", server.sessions.current("k1")?.apiKey)
        }

    @Test
    fun `a 401 refreshes the token once and retries and a second 401 is a refused login`() =
        runTest {
            var libraryCalls = 0
            val server =
                Server(
                    route {
                        when {
                            "/api/Library/libraries" in it.url -> {
                                libraryCalls++
                                if (it.headers["Authorization"] == "Bearer ${jwt(FAR)}") {
                                    FakeHttpTransport.ok("", 401)
                                } else {
                                    FakeHttpTransport.ok("""[{"id":3,"name":"Manga"}]""")
                                }
                            }

                            "/api/Account/refresh-token" in it.url -> {
                                FakeHttpTransport.ok("""{"token":"NEW","refreshToken":"R2"}""")
                            }

                            else -> {
                                null
                            }
                        }
                    },
                )
            val api = server.api(login)
            val ok = assertIs<Outcome.Success<List<KavitaLibrary>>>(api.libraries())
            assertEquals(1, ok.value.size)
            assertEquals(2, libraryCalls)
            val refresh = server.transport.requests.single { "refresh-token" in it.url }
            assertTrue(""""refreshToken":"R1"""" in refresh.body.orEmpty())
            assertEquals("R2", server.sessions.current("k1")?.refreshToken)

            val refused =
                Server {
                    if ("/api/Plugin/authenticate" in
                        it.url
                    ) {
                        FakeHttpTransport.ok(userJson())
                    } else {
                        FakeHttpTransport.ok("", 401)
                    }
                }
            val error = (refused.api(login).libraries() as Outcome.Failure).error
            assertEquals(401, assertIs<AppError.Http>(error).status)
            // Sign in, the refused call, one refresh that is refused, a new sign in, and the one retry that is refused too.
            assertEquals(1, refused.transport.requests.count { "refresh-token" in it.url })
        }

    @Test
    fun `a token that is about to end is renewed before it is used`() =
        runTest {
            val old = jwt(1_700_000_010L)
            val server = Server(route())
            server.sessions.store("k1", KavitaSession(old, "R0", null, 1_700_000_010_000L))
            val api = server.api(login, nowMillis = 1_700_000_000_000L)
            assertIs<Outcome.Success<*>>(api.libraries())
            assertEquals(
                0,
                server.transport.requests.count { "Authorization" in it.headers && it.headers["Authorization"] == "Bearer $old" },
            )
        }

    @Test
    fun `a refused sign in is a login error and nothing is kept`() =
        runTest {
            val server = Server { FakeHttpTransport.ok("", 401) }
            val error = (server.api(login).libraries() as Outcome.Failure).error
            assertEquals(401, assertIs<AppError.Http>(error).status)
            assertNull(server.sessions.current("k1"))
        }

    @Test
    fun `no saved login is a refused login without a request`() =
        runTest {
            val server = Server(route())
            val error =
                (
                    KavitaSourceClient(
                        "server:k1",
                        server.api(null),
                        emptyList(),
                    ).search(SourceSearchQuery()) as Outcome.Failure
                ).error
            assertEquals(401, assertIs<AppError.Http>(error).status)
            assertTrue(server.transport.requests.isEmpty())
        }

    @Test
    fun `paging is one based on the wire and the cursor holds the next page`() =
        runTest {
            val server = Server(route())
            val client = client(server)
            val first = (client.search(SourceSearchQuery()) as Outcome.Success).value
            assertTrue(
                "PageNumber=1" in
                    server.transport.requests
                        .last()
                        .url,
            )
            assertEquals("""{"page":1}""", first.metadata)
            val second = (client.search(SourceSearchQuery(metadata = first.metadata)) as Outcome.Success).value
            assertTrue(
                "PageNumber=2" in
                    server.transport.requests
                        .last()
                        .url,
            )
            assertNull(second.metadata)
        }

    @Test
    fun `without a pagination header a short page is the last`() =
        runTest {
            val server = Server { if ("/api/Plugin" in it.url) FakeHttpTransport.ok(userJson()) else FakeHttpTransport.ok("[$series]") }
            val page = (client(server).search(SourceSearchQuery()) as Outcome.Success<SourceSearchPage>).value
            assertNull(page.metadata)
        }

    @Test
    fun `feeds map to endpoints and a library feed filters by library`() =
        runTest {
            val server = Server(route())
            val client = client(server, listOf(ServerLibrary("3", "Manga")))
            assertEquals(listOf("recent", "updated", "ondeck", "all", "library:3"), client.feeds.map { it.id })
            client.search(SourceSearchQuery(feed = "recent"))
            assertTrue(
                "/api/Series/recently-added-v2?" in
                    server.transport.requests
                        .last()
                        .url,
            )
            client.search(SourceSearchQuery(feed = "ondeck"))
            assertTrue(
                "/api/Series/on-deck?" in
                    server.transport.requests
                        .last()
                        .url,
            )
            client.search(SourceSearchQuery(feed = "updated"))
            assertTrue(
                "/api/Series/recently-updated-series?" in
                    server.transport.requests
                        .last()
                        .url,
            )
            client.search(SourceSearchQuery(feed = "library:3"))
            val filtered = server.transport.requests.last()
            assertTrue("/api/Series/all-v2?" in filtered.url)
            assertTrue(""""field":19""" in filtered.body.orEmpty() && """"value":"3"""" in filtered.body.orEmpty())
        }

    @Test
    fun `search uses the search endpoint and keeps the library filter`() =
        runTest {
            val found = """{"series":[{"seriesId":7,"name":"One Piece","libraryId":3},{"seriesId":8,"name":"One Punch","libraryId":4}]}"""
            val server = Server(route { if ("/api/Search/search" in it.url) FakeHttpTransport.ok(found) else null })
            val titles = (client(server).search(SourceSearchQuery(title = "one p", feed = "library:3")) as Outcome.Success).value
            assertTrue(
                "queryString=one%20p" in
                    server.transport.requests
                        .last()
                        .url,
            )
            assertEquals(listOf("7"), titles.results.map { it.mangaId })
            assertEquals("$KAVITA_BASE/api/Image/series-cover?seriesId=7", titles.results.single().image)
        }

    @Test
    fun `a series maps its details and carries no login`() =
        runTest {
            val server = Server(route())
            val manga = (client(server).details("7") as Outcome.Success).value
            assertEquals("One Piece", manga.title)
            assertEquals("Pirates", manga.summary)
            assertEquals(listOf("Action", "Sea"), manga.tags)
            assertEquals("Oda", manga.author)
            assertEquals("Shueisha", manga.publisher)
            assertEquals(6, manga.chapterCount)
            assertTrue(manga.completed)
            assertEquals(SourceMedium.Comics, manga.medium)
            assertTrue(manga.contentRating != null)
            assertNull(manga.headers)
            assertFalse(manga.toString().contains("KEY"))
            assertFalse(manga.toString().contains("apiKey"))
        }

    @Test
    fun `volumes come first then loose chapters then specials last with the volume and number`() =
        runTest {
            val server = Server(route())
            val chapters = (client(server).chapters("7") as Outcome.Success).value
            assertEquals(listOf("101", "111", "112", "121", "122", "131"), chapters.map { it.id })
            assertEquals(listOf("Volume 1", "Chapter 5", "Chapter 6", "Thirty", "Chapter 31", "Omake"), chapters.map { it.name })
            assertEquals(listOf(1.0, 5.0, 6.0, 30.0, 31.0, 0.0), chapters.map { it.number })
            assertEquals(listOf("1", "2", "2", null, null, null), chapters.map { it.volume })
            assertEquals(1_577_923_200_000L, chapters[1].timeEpochMillis)
            assertEquals(1_704_164_645_000L, chapters[0].timeEpochMillis)
        }

    @Test
    fun `the finished chapters of a series are reported for the read marks`() =
        runTest {
            val server = Server(route())
            val reported = mutableListOf<Pair<String, List<FinishedBook>>>()
            val client = client(server, seen = FinishedSeen { id, books -> reported += id to books })
            client.chapters("7")
            assertEquals("7", reported.single().first)
            assertEquals(listOf("111"), reported.single().second.map { it.id })
            assertEquals(
                1_714_979_289_000L,
                reported
                    .single()
                    .second
                    .single()
                    .atEpochMillis,
            )
        }

    @Test
    fun `page urls count from zero and carry no key`() =
        runTest {
            val info = """{"seriesId":7,"volumeId":11,"libraryId":3,"pages":3,"seriesFormat":1}"""
            val server = Server(route { if ("/api/Reader/chapter-info" in it.url) FakeHttpTransport.ok(info) else null })
            val content = (client(server).chapterPages("7", "111") as Outcome.Success).value
            assertEquals(
                listOf(
                    "$KAVITA_BASE/api/Reader/image?chapterId=111&page=0",
                    "$KAVITA_BASE/api/Reader/image?chapterId=111&page=1",
                    "$KAVITA_BASE/api/Reader/image?chapterId=111&page=2",
                ),
                content.pages,
            )
            assertNull(content.headers)
            assertTrue(content.pageHeaders.isEmpty())
            assertFalse(content.toString().contains("KEY"))
            assertFalse(content.toString().contains("apiKey"))
        }

    @Test
    fun `epub and pdf chapters go through the book path to the download`() =
        runTest {
            for (format in listOf(3, 4)) {
                val info = """{"seriesId":7,"volumeId":11,"libraryId":3,"pages":300,"seriesFormat":$format}"""
                val server = Server(route { if ("/api/Reader/chapter-info" in it.url) FakeHttpTransport.ok(info) else null })
                val content = (client(server).chapterPages("7", "111") as Outcome.Success).value
                assertEquals("$KAVITA_BASE/api/Download/chapter?chapterId=111", content.book?.url)
                assertNull(content.book?.headers)
                assertTrue(content.pages.isEmpty())
            }
        }

    @Test
    fun `a chapter with no pages is a clear source error`() =
        runTest {
            val info = """{"seriesId":7,"pages":0,"seriesFormat":1}"""
            val server = Server(route { if ("/api/Reader/chapter-info" in it.url) FakeHttpTransport.ok(info) else null })
            val failure = assertIs<Outcome.Failure>(client(server).chapterPages("7", "111"))
            assertIs<AppError.Source>(failure.error)
        }

    @Test
    fun `a body that is not kavita is a parse error`() =
        runTest {
            val server =
                Server {
                    if ("/api/Plugin" in
                        it.url
                    ) {
                        FakeHttpTransport.ok(userJson())
                    } else {
                        FakeHttpTransport.ok("<html>nginx</html>")
                    }
                }
            assertIs<AppError.Parse>((client(server).search(SourceSearchQuery()) as Outcome.Failure).error)
        }
}
