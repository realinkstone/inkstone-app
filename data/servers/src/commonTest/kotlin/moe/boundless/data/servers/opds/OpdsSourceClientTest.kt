package moe.boundless.data.servers.opds

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.network.TransportResponse
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.core.testing.FakeSecretStore
import moe.boundless.data.servers.DefaultServerAuth
import moe.boundless.data.servers.FakeServerRepository
import moe.boundless.data.servers.ServerAuthKind
import moe.boundless.data.servers.ServerLibrary
import moe.boundless.data.servers.ServerLogin
import moe.boundless.data.servers.ServerSecrets
import moe.boundless.data.servers.ServerTransports
import moe.boundless.data.servers.opdsServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpdsSourceClientTest {
    private val sections =
        listOf(ServerLibrary("$OPDS_ORIGIN/opds/new", "Recently added"), ServerLibrary("$OPDS_ORIGIN/opds/authors", "Authors"))

    private fun serve(url: String): Outcome<TransportResponse> =
        when {
            url == OPDS_BASE -> FakeHttpTransport.ok(atomRoot)
            url.endsWith("/opds/osd") -> FakeHttpTransport.ok(openSearch)
            url.startsWith("$OPDS_ORIGIN/opds/search/") -> FakeHttpTransport.ok(atomBooks)
            url.endsWith("/opds/new") || url.contains("offset=60") -> FakeHttpTransport.ok(atomBooks)
            url.endsWith("/opds/series/9") -> FakeHttpTransport.ok(atomSeries)
            url.endsWith("/opds/series/saga") -> FakeHttpTransport.ok(atomSeriesOfVolumes)
            url.endsWith("/opds/volume/1") -> FakeHttpTransport.ok(atomVolume)
            else -> FakeHttpTransport.ok("", 404)
        }

    private fun make(
        login: ServerLogin? = ServerLogin(ServerAuthKind.Basic, "ann", "pw"),
        handler: (String) -> Outcome<TransportResponse> = ::serve,
    ): Pair<OpdsSourceClient, FakeHttpTransport> {
        val transport = FakeHttpTransport { handler(it.url) }
        return OpdsSourceClient("server:opd001", OPDS_BASE, OpdsApi(OPDS_BASE, transport) { login }, sections) to transport
    }

    private suspend fun OpdsSourceClient.cards(feed: String = "recent") = (search(SourceSearchQuery(feed = feed)) as Outcome.Success).value

    @Test
    fun `the sections of the catalog are the feeds and the first one is the default`() {
        val (client, _) = make()
        assertEquals(listOf("recent", "feed:$OPDS_ORIGIN/opds/authors"), client.feeds.map { it.id })
        assertEquals(listOf("Recently added", "Authors"), client.feeds.map { it.name })
        val empty = OpdsSourceClient("server:o", OPDS_BASE, OpdsApi(OPDS_BASE, FakeHttpTransport()) { null }, emptyList())
        assertEquals(listOf("recent"), empty.feeds.map { it.id })
    }

    @Test
    fun `a feed lists books and sections as titles and the next link is the cursor`() =
        runTest {
            val (client, transport) = make()
            val page = client.cards()
            assertEquals("$OPDS_ORIGIN/opds/new", transport.requests.last().url)
            assertEquals(listOf("Dune", "Pages", "Berserk", "Rar only"), page.results.map { it.title })
            assertEquals("Frank Herbert", page.results[0].author)
            assertEquals("$OPDS_ORIGIN/thumb/1.jpg", page.results[0].image)
            assertNull(page.results[0].headers)
            assertTrue(page.metadata!!.contains("offset=60"))
            client.search(SourceSearchQuery(metadata = page.metadata))
            assertEquals("$OPDS_ORIGIN/opds/new?offset=60", transport.requests.last().url)
        }

    @Test
    fun `search expands the open search template from the root and remembers it`() =
        runTest {
            val (client, transport) = make()
            client.search(SourceSearchQuery(title = "one piece"))
            assertEquals(
                listOf(OPDS_BASE, "$OPDS_ORIGIN/opds/osd", "$OPDS_ORIGIN/opds/search/one%20piece"),
                transport.requests.map { it.url },
            )
            client.search(SourceSearchQuery(title = "dune"))
            assertEquals("$OPDS_ORIGIN/opds/search/dune", transport.requests.last().url)
            assertEquals(4, transport.requests.size)
        }

    @Test
    fun `a catalog with no search says so`() =
        runTest {
            val (client, _) = make { FakeHttpTransport.ok(HEAD_ONLY) }
            val error = (client.search(SourceSearchQuery(title = "x")) as Outcome.Failure).error
            assertIs<AppError.Source>(error)
        }

    @Test
    fun `a book is a title with one chapter per readable format in the order the reader prefers`() =
        runTest {
            val (client, _) = make()
            val cards = client.cards().results
            val dune = cards[0]
            val chapters = (client.chapters(dune.mangaId) as Outcome.Success).value
            assertEquals(listOf("epub", "pdf"), chapters.map { it.id })
            assertEquals(listOf("Dune (EPUB)", "Dune (PDF)"), chapters.map { it.name })
            val details = (client.details(dune.mangaId) as Outcome.Success).value
            assertEquals(2, details.chapterCount)
            assertEquals("Spice & sand.", details.summary)
            assertEquals(SourceMedium.Novel, details.medium)

            val pages = cards[1]
            assertEquals(listOf("pse", "cbz"), (client.chapters(pages.mangaId) as Outcome.Success).value.map { it.id })
            assertEquals(SourceMedium.Comics, (client.details(pages.mangaId) as Outcome.Success).value.medium)
        }

    @Test
    fun `epub goes through the book path and the login is not in the address`() =
        runTest {
            val (client, _) = make()
            val dune = client.cards().results[0]
            val content = (client.chapterPages(dune.mangaId, "epub") as Outcome.Success).value
            assertEquals("$OPDS_ORIGIN/get/1.epub", content.book?.url)
            assertNull(content.book?.headers)
            assertTrue(content.pages.isEmpty())
            assertFalse(content.toString().contains("pw"))
            assertEquals("$OPDS_ORIGIN/get/1.pdf", (client.chapterPages(dune.mangaId, "pdf") as Outcome.Success).value.book?.url)
        }

    @Test
    fun `a page stream gives zero based page addresses and cbz is the other way in`() =
        runTest {
            val (client, _) = make()
            val pages = client.cards().results[1]
            val content = (client.chapterPages(pages.mangaId, "pse") as Outcome.Success).value
            assertEquals(
                listOf(0, 1, 2).map { "$OPDS_ORIGIN/pse/2/$it?w=2000" },
                content.pages,
            )
            assertNull(content.book)
            val cbz = (client.chapterPages(pages.mangaId, "cbz") as Outcome.Success).value
            assertEquals("$OPDS_ORIGIN/get/2.cbz", cbz.book?.url)
        }

    @Test
    fun `a format the reader cannot open is reported and one with nothing to read is too`() =
        runTest {
            val (client, _) = make()
            val cards = client.cards().results
            val rar = cards[3]
            val chapters = (client.chapters(rar.mangaId) as Outcome.Success).value
            assertEquals(listOf("cbr"), chapters.map { it.id })
            val failure = assertIs<Outcome.Failure>(client.chapterPages(rar.mangaId, "cbr"))
            assertIs<AppError.Source>(failure.error)
            assertTrue("CBR" in failure.error.message)
            assertIs<AppError.NotFound>((client.chapters("not-a-title") as Outcome.Failure).error)
        }

    @Test
    fun `a section is a title whose chapters are the books on its page`() =
        runTest {
            val (client, _) = make()
            val berserk = client.cards().results[2]
            val details = (client.details(berserk.mangaId) as Outcome.Success).value
            assertEquals(2, details.chapterCount)
            assertEquals("$OPDS_ORIGIN/thumb/s9.jpg", details.image)
            val chapters = (client.chapters(berserk.mangaId) as Outcome.Success).value
            assertEquals(listOf("Berserk 1", "Berserk 2"), chapters.map { it.name })
            assertEquals(listOf(1.0, 2.0), chapters.map { it.number })
            val content = (client.chapterPages(berserk.mangaId, chapters[1].id) as Outcome.Success).value
            assertEquals("$OPDS_ORIGIN/get/b2.cbz", content.book?.url)
        }

    @Test
    fun `a section of sections is followed one level`() =
        runTest {
            val (client, _) = make()
            val saga =
                OpdsRef(OpdsRef.SECTION, "Saga", h = "$OPDS_ORIGIN/opds/series/saga").encode()
            val chapters = (client.chapters(saga) as Outcome.Success).value
            assertEquals(listOf("Saga 1"), chapters.map { it.name })
            assertEquals(SourceMedium.Novel, (client.details(saga) as Outcome.Success).value.medium)
        }

    @Test
    fun `a basic login goes in the header of every request and never in an address`() =
        runTest {
            val (client, transport) = make()
            client.cards()
            client.search(SourceSearchQuery(title = "x"))
            assertTrue(transport.requests.isNotEmpty())
            assertTrue(transport.requests.all { it.headers["Authorization"] == "Basic YW5uOnB3" })
            assertTrue(transport.requests.none { "pw" in it.url || "ann" in it.url })
            val (open, openTransport) = make(login = ServerLogin(ServerAuthKind.None, null, ""))
            open.cards()
            assertNull(openTransport.requests.single().headers["Authorization"])
        }

    @Test
    fun `a refused login is an http 401 error and no login is one too`() =
        runTest {
            val (client, _) = make { FakeHttpTransport.ok("", 401) }
            assertEquals(401, assertIs<AppError.Http>((client.search(SourceSearchQuery()) as Outcome.Failure).error).status)
            val (none, transport) = make(login = null)
            assertEquals(401, assertIs<AppError.Http>((none.search(SourceSearchQuery()) as Outcome.Failure).error).status)
            assertTrue(transport.requests.isEmpty())
        }

    @Test
    fun `a page that is not a catalog is a parse error`() =
        runTest {
            val (client, _) = make { FakeHttpTransport.ok("<html>nginx</html>") }
            assertIs<AppError.Parse>((client.search(SourceSearchQuery()) as Outcome.Failure).error)
        }

    @Test
    fun `the basic login is given only for the catalogs own origin and an open catalog gets an empty set`() =
        runTest {
            val secrets = ServerSecrets(FakeSecretStore())
            secrets.put(opdsServer.id, "pw")
            val auth = DefaultServerAuth(FakeServerRepository(), secrets, ServerTransports { error("no network") })
            assertEquals(mapOf("Authorization" to "Basic YW5uOnB3"), auth.headersFor("server:opd001", "$OPDS_ORIGIN/thumb/1.jpg"))
            assertNull(auth.headersFor("server:opd001", "https://evil.example/thumb/1.jpg"))
            assertNull(auth.headersFor("server:opd001", "http://192.168.1.20:9999/thumb/1.jpg"))
            assertEquals("$OPDS_ORIGIN/thumb/1.jpg", auth.urlFor("server:opd001", "$OPDS_ORIGIN/thumb/1.jpg"))

            val open = opdsServer.copy(authKind = ServerAuthKind.None, username = null)
            val openAuth =
                DefaultServerAuth(
                    FakeServerRepository(listOf(open)),
                    ServerSecrets(FakeSecretStore()),
                    ServerTransports { error("no network") },
                )
            assertEquals(emptyMap<String, String>(), openAuth.headersFor("server:opd001", "$OPDS_ORIGIN/get/1.epub"))
            assertNotNull(openAuth.transportFor("server:opd001"))
        }

    private companion object {
        const val HEAD_ONLY = """<?xml version="1.0"?><feed xmlns="http://www.w3.org/2005/Atom"><title>No search</title></feed>"""
    }
}
