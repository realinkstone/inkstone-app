package moe.boundless.data.servers

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.data.servers.komga.KomgaApi
import moe.boundless.data.servers.komga.KomgaSourceClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KomgaSourceClientTest {
    private val base = "http://192.168.1.20:25600"
    private val seriesJson =
        """{"id":"S1","name":"One","booksCount":2,"metadata":{"status":"ENDED","title":"One Piece","summary":"s","genres":["Action"],"tags":["Sea"],"ageRating":18},"booksMetadata":{"authors":[{"name":"Oda","role":"writer"}]}}"""

    private fun book(
        id: String,
        profile: String,
        pages: Int,
        extra: String = "",
    ) =
        """{"id":"$id","seriesId":"S1","seriesTitle":"One Piece","name":"b$id","number":1,"created":"2024-01-02T03:04:05Z","media":{"status":"READY","mediaType":"x","mediaProfile":"$profile","pagesCount":$pages},"metadata":{"title":"","numberSort":2.5,"releaseDate":"2020-01-02"}$extra}"""

    private fun client(
        libraries: List<ServerLibrary> = emptyList(),
        handler: (TransportRequest) -> Outcome<moe.boundless.core.network.TransportResponse>,
    ): Pair<KomgaSourceClient, FakeHttpTransport> {
        val transport = FakeHttpTransport { handler(it) }
        val login = ServerLogin(ServerAuthKind.ApiKey, null, "SECRET")
        return KomgaSourceClient("server:abc123", KomgaApi(base, transport) { login }, libraries) to transport
    }

    private fun page(
        content: String,
        last: Boolean,
    ) = FakeHttpTransport.ok("""{"content":[$content],"last":$last,"number":0,"totalPages":2}""")

    @Test
    fun `paging is zero based and the cursor holds the next page number`() =
        runTest {
            val (client, transport) = client { page(seriesJson, last = false) }
            val first = assertIs<Outcome.Success<*>>(client.search(SourceSearchQuery())).value as moe.boundless.core.model.SourceSearchPage
            assertTrue("page=0" in transport.requests.last().url)
            assertEquals("""{"page":1}""", first.metadata)
            client.search(SourceSearchQuery(metadata = first.metadata))
            assertTrue("page=1" in transport.requests.last().url)
        }

    @Test
    fun `the last page has no cursor`() =
        runTest {
            val (client, _) = client { page(seriesJson, last = true) }
            val result = (client.search(SourceSearchQuery()) as Outcome.Success).value
            assertNull(result.metadata)
        }

    @Test
    fun `feeds map to the right endpoints and a library feed filters by library`() =
        runTest {
            val (client, transport) = client(listOf(ServerLibrary("L1", "Manga"))) { page("", last = true) }
            assertEquals(listOf("recent", "new", "updated", "ondeck", "all", "library:L1"), client.feeds.map { it.id })
            assertEquals("Library: Manga", client.feeds.last().name)
            client.search(SourceSearchQuery(feed = "new"))
            assertTrue("/api/v1/series/new?" in transport.requests.last().url)
            client.search(SourceSearchQuery(feed = "library:L1"))
            assertTrue("library_id=L1" in transport.requests.last().url)
            client.search(SourceSearchQuery(title = "one piece", feed = "library:L1"))
            assertTrue("search=one%20piece" in transport.requests.last().url)
            assertTrue("library_id=L1" in transport.requests.last().url)
        }

    @Test
    fun `on deck maps books to their series once`() =
        runTest {
            val (client, _) = client { page(book("B1", "DIVINA", 3) + "," + book("B2", "DIVINA", 3), last = true) }
            val titles = (client.search(SourceSearchQuery(feed = "ondeck")) as Outcome.Success).value.results
            assertEquals(listOf("S1"), titles.map { it.mangaId })
            assertEquals("One Piece", titles.single().title)
        }

    @Test
    fun `a series maps its fields and carries no login`() =
        runTest {
            val (client, _) =
                client {
                    if ("/books" in it.url) page(book("B1", "DIVINA", 3), last = true) else FakeHttpTransport.ok(seriesJson)
                }
            val manga = (client.details("S1") as Outcome.Success).value
            assertEquals("One Piece", manga.title)
            assertEquals("$base/api/v1/series/S1/thumbnail", manga.image)
            assertEquals("Oda", manga.author)
            assertEquals(listOf("Action", "Sea"), manga.tags)
            assertTrue(manga.completed)
            assertEquals(SourceMedium.Comics, manga.medium)
            assertNotNull(manga.contentRating)
            assertNull(manga.headers)
            assertFalse(manga.toString().contains("SECRET"))
        }

    @Test
    fun `a series of only epubs is a novel and a mixed one stays comics`() =
        runTest {
            val epubs = book("B1", "EPUB", 0) + "," + book("B2", "EPUB", 0)
            val mixed = book("B1", "EPUB", 0) + "," + book("B2", "DIVINA", 4)
            var books = epubs
            val (client, _) = client { if ("/books" in it.url) page(books, last = true) else FakeHttpTransport.ok(seriesJson) }
            assertEquals(SourceMedium.Novel, (client.details("S1") as Outcome.Success).value.medium)
            books = mixed
            assertEquals(SourceMedium.Comics, (client.details("S1") as Outcome.Success).value.medium)
        }

    @Test
    fun `chapters are the books with their number name and date`() =
        runTest {
            val (client, transport) =
                client {
                    page(
                        book("B1", "DIVINA", 3) + "," + book("B2", "DIVINA", 3, ""","readProgress":{"page":2,"completed":false}"""),
                        last = true,
                    )
                }
            val chapters = (client.chapters("S1") as Outcome.Success).value
            assertEquals(listOf("B1", "B2"), chapters.map { it.id })
            assertEquals("bB1", chapters[0].name)
            assertEquals(2.5, chapters[0].number)
            assertEquals(1_577_923_200_000L, chapters[0].timeEpochMillis)
            assertTrue("unpaged=true" in transport.requests.last().url)
        }

    @Test
    fun `page urls count from one and carry no login`() =
        runTest {
            val pages = """[{"number":1,"mediaType":"image/jpeg"},{"number":2,"mediaType":"image/avif"}]"""
            val (client, _) =
                client {
                    if (it.url.endsWith(
                            "/pages",
                        )
                    ) {
                        FakeHttpTransport.ok(pages)
                    } else {
                        FakeHttpTransport.ok(book("B1", "DIVINA", 2))
                    }
                }
            val content = (client.chapterPages("S1", "B1") as Outcome.Success).value
            assertEquals(listOf("$base/api/v1/books/B1/pages/1", "$base/api/v1/books/B1/pages/2?convert=jpeg"), content.pages)
            assertNull(content.headers)
            assertTrue(content.pageHeaders.isEmpty())
            assertFalse(content.toString().contains("SECRET"))
        }

    @Test
    fun `epub and pdf books go through the book path to the file`() =
        runTest {
            for (profile in listOf("EPUB", "PDF")) {
                val (client, _) = client { FakeHttpTransport.ok(book("B1", profile, 0)) }
                val content = (client.chapterPages("S1", "B1") as Outcome.Success).value
                assertEquals("$base/api/v1/books/B1/file", content.book?.url)
                assertNull(content.book?.headers)
                assertTrue(content.pages.isEmpty())
            }
        }

    @Test
    fun `an unanalysed book is a clear source error`() =
        runTest {
            val unanalysed = """{"id":"B1","media":{"status":"UNKNOWN","mediaType":"","pagesCount":0}}"""
            val (client, _) = client { FakeHttpTransport.ok(unanalysed) }
            val failure = assertIs<Outcome.Failure>(client.chapterPages("S1", "B1"))
            assertIs<AppError.Source>(failure.error)
            assertTrue("analysed" in failure.error.message)
        }

    @Test
    fun `a refused login is an http 401 or 403 error`() =
        runTest {
            for (status in listOf(401, 403)) {
                val (client, _) = client { FakeHttpTransport.ok("", status) }
                val error = (client.search(SourceSearchQuery()) as Outcome.Failure).error
                assertEquals(status, assertIs<AppError.Http>(error).status)
            }
        }

    @Test
    fun `the login goes in the request header and nowhere in the address`() =
        runTest {
            val (client, transport) = client { page("", last = true) }
            client.search(SourceSearchQuery(title = "x"))
            val request = transport.requests.single()
            assertEquals("SECRET", request.headers["X-API-Key"])
            assertFalse(request.url.contains("SECRET"))
        }

    @Test
    fun `a body that is not komga is a parse error`() =
        runTest {
            val (client, _) = client { FakeHttpTransport.ok("<html>nginx</html>") }
            assertIs<AppError.Parse>((client.search(SourceSearchQuery()) as Outcome.Failure).error)
        }
}
