package moe.boundless.data.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.BookFile
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.testing.TestDispatcherProvider
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

/** A source's chapter that is a book file: downloaded, read with the Local Files readers, and kept on disk by the chapter. */
class DefaultBookResolverTest {
    private val fileSystem = FileSystem.SYSTEM
    private val temp: Path = Files.createTempDirectory("boundless-source-books").toString().toPath()
    private val root: Path = temp / "books"
    private val log = InMemoryErrorLog()
    private var now = System.currentTimeMillis()

    private object Clockwork : Clock {
        var millis = 0L

        override fun now(): Instant = Instant.fromEpochMilliseconds(millis)
    }

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(temp)
    }

    private fun resolver(
        transport: FakeHttpTransport,
        pdf: PdfRasterizer? = null,
    ): DefaultBookResolver {
        Clockwork.millis = now
        return DefaultBookResolver(
            fileSystem = fileSystem,
            transport = transport,
            root = root,
            pdf = pdf,
            clock = Clockwork,
            dispatchers = TestDispatcherProvider(Dispatchers.Unconfined),
            errorLog = log,
        )
    }

    private fun words(
        word: String,
        count: Int = 150,
    ) = List(count) { word }.joinToString(" ")

    private fun page(body: String) = """<html xmlns="http://www.w3.org/1999/xhtml"><body>$body</body></html>"""

    private fun zipOf(entries: Map<String, ByteArray>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun epub(docs: Map<String, String>): ByteArray {
        val manifest = StringBuilder()
        val spine = StringBuilder()
        docs.keys.forEachIndexed { i, name ->
            manifest.append("""<item id="d$i" href="$name" media-type="application/xhtml+xml"/>""")
            spine.append("""<itemref idref="d$i"/>""")
        }
        val entries = LinkedHashMap<String, ByteArray>()
        entries["META-INF/container.xml"] =
            """<container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>""".encodeToByteArray()
        entries["OEBPS/content.opf"] =
            (
                """<package xmlns="http://www.idpf.org/2007/opf" version="3.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">""" +
                    """<dc:title>Sample Book</dc:title><dc:creator>An Author</dc:creator></metadata>""" +
                    """<manifest>$manifest</manifest><spine>$spine</spine></package>"""
            ).encodeToByteArray()
        for ((name, text) in docs) entries["OEBPS/$name"] = text.encodeToByteArray()
        return zipOf(entries)
    }

    private val twoChapters =
        epub(
            mapOf(
                "a.xhtml" to page("<h1>Gate</h1><p>${words("alpha")}</p>"),
                "b.xhtml" to page("<h1>Road</h1><p>${words("beta")}</p>"),
            ),
        )

    private val book = BookFile("https://files.example/book.epub", mapOf("Cookie" to "s=1", "Referer" to "https://files.example/f"))

    private class FakePdf(
        private val pages: Int,
        private val failOn: Set<Int> = emptySet(),
    ) : PdfRasterizer {
        var rendered = 0

        override suspend fun pageCount(file: Path): Int? = pages

        override suspend fun renderPage(
            file: Path,
            pageNumber: Int,
            maxDimension: Int,
        ): ByteArray? {
            rendered++
            return if (pageNumber in failOn) null else byteArrayOf(0xFF.toByte(), 0xD8.toByte(), pageNumber.toByte())
        }
    }

    private val pdfBytes = "%PDF-1.4\n1 0 obj\n<<>>\nendobj\n".encodeToByteArray() + ByteArray(40)

    @Test
    fun `an epub becomes the text of a novel chapter and the request carries the source's headers`() =
        runTest {
            val transport = FakeHttpTransport { FakeHttpTransport.bytes(twoChapters) }

            val content = (resolver(transport).resolve("src", "m1", "c1", book) as Outcome.Success).value

            val text = assertNotNull(content.text)
            assertTrue("alpha" in text && "beta" in text && "Gate" in text && "Road" in text)
            assertTrue(content.pages.isEmpty())
            assertNull(content.book)
            val request = transport.requests.single()
            assertEquals("GET", request.method)
            assertEquals("https://files.example/book.epub", request.url)
            assertEquals("s=1", request.headers["Cookie"])
            assertEquals("https://files.example/f", request.headers["Referer"])
            assertTrue(request.headers["User-Agent"].orEmpty().startsWith("Mozilla/5.0"))
        }

    @Test
    fun `the download is read with a byte cap and a body past it is too large`() =
        runTest {
            val capped = FakeHttpTransport { FakeHttpTransport.unreachable("The response is too large.") }
            val failure = resolver(capped).resolve("src", "m1", "c1", book) as Outcome.Failure
            assertIs<AppError.InvalidInput>(failure.error)
            assertTrue("150 MB" in failure.error.message)
            assertEquals(150L * 1024 * 1024 + 1, capped.requests.single().maxBodyBytes)
        }

    @Test
    fun `a book of a server goes over the servers transport with its login and never the shared one`() =
        runTest {
            val shared = FakeHttpTransport { FakeHttpTransport.bytes(twoChapters) }
            val own = FakeHttpTransport { FakeHttpTransport.bytes(twoChapters) }
            val auth =
                object : moe.boundless.data.sources.runtime.ServerAuth {
                    override suspend fun headersFor(
                        sourceId: String,
                        url: String,
                    ) = if (url.startsWith("http://nas.local")) mapOf("X-API-Key" to "K") else null

                    override suspend fun urlFor(
                        sourceId: String,
                        url: String,
                    ) = "$url?apiKey=Q"

                    override fun transportFor(sourceId: String) = own
                }
            val resolver =
                DefaultBookResolver(
                    fileSystem,
                    shared,
                    root,
                    null,
                    Clockwork.also {
                        it.millis = now
                    },
                    TestDispatcherProvider(Dispatchers.Unconfined),
                    log,
                    auth,
                )
            val ok = resolver.resolve("server:s1", "m", "c", BookFile("http://nas.local/api/v1/books/1/file", null))
            assertIs<Outcome.Success<*>>(ok)
            assertEquals("K", own.requests.single().headers["X-API-Key"])
            assertEquals("http://nas.local/api/v1/books/1/file?apiKey=Q", own.requests.single().url)
            assertTrue(shared.requests.isEmpty())
            val elsewhere = resolver.resolve("server:s1", "m", "c2", BookFile("https://evil.example/book.epub", null))
            assertIs<Outcome.Failure>(elsewhere)
            assertTrue(own.requests.size == 1 && shared.requests.isEmpty())
        }

    @Test
    fun `a user agent the source names is the one that goes out`() =
        runTest {
            val transport = FakeHttpTransport { FakeHttpTransport.bytes(twoChapters) }

            resolver(transport).resolve("src", "m1", "c1", BookFile("https://files.example/b", mapOf("user-agent" to "Own/1.0")))

            assertEquals(mapOf("user-agent" to "Own/1.0"), transport.requests.single().headers)
        }

    @Test
    fun `a book read before is answered from disk without asking the network again`() =
        runTest {
            val transport = FakeHttpTransport { FakeHttpTransport.bytes(twoChapters) }
            val first = (resolver(transport).resolve("src", "m1", "c1", book) as Outcome.Success).value

            // A new download address for the same chapter: the address can expire, the chapter does not.
            val again =
                (
                    resolver(
                        transport,
                    ).resolve("src", "m1", "c1", BookFile("https://files.example/book.epub?session=2", null)) as Outcome.Success
                ).value

            assertEquals(first.text, again.text)
            assertEquals(1, transport.requests.size)
        }

    @Test
    fun `two chapters are two books`() =
        runTest {
            val transport = FakeHttpTransport { FakeHttpTransport.bytes(twoChapters) }
            val r = resolver(transport)

            r.resolve("src", "m1", "c1", book)
            r.resolve("src", "m1", "c2", book)

            assertEquals(2, transport.requests.size)
        }

    @Test
    fun `a pdf is drawn page by page into files on disk and kept`() =
        runTest {
            val transport = FakeHttpTransport { FakeHttpTransport.bytes(pdfBytes) }
            val pdf = FakePdf(pages = 3)
            val r = resolver(transport, pdf)

            val content = (r.resolve("src", "m1", "c1", BookFile("https://files.example/b.pdf", null)) as Outcome.Success).value

            assertEquals(3, content.pages.size)
            assertTrue(content.pages.all { it.startsWith("file://") && fileSystem.exists(it.removePrefix("file://").toPath()) })
            assertNull(content.text)
            assertEquals(3, pdf.rendered)

            val again = (r.resolve("src", "m1", "c1", BookFile("https://files.example/b.pdf?x=1", null)) as Outcome.Success).value
            assertEquals(content.pages, again.pages)
            assertEquals(3, pdf.rendered)
            assertEquals(1, transport.requests.size)
        }

    @Test
    fun `a page of a pdf that fails to draw is left out`() =
        runTest {
            val transport = FakeHttpTransport { FakeHttpTransport.bytes(pdfBytes) }

            val content =
                (
                    resolver(
                        transport,
                        FakePdf(pages = 3, failOn = setOf(2)),
                    ).resolve("src", "m1", "c1", book) as Outcome.Success
                ).value

            assertEquals(2, content.pages.size)
        }

    @Test
    fun `a pdf on a device with no rasterizer says so`() =
        runTest {
            val transport = FakeHttpTransport { FakeHttpTransport.bytes(pdfBytes) }

            val error = (resolver(transport, pdf = null).resolve("src", "m1", "c1", book) as Outcome.Failure).error

            assertEquals(AppError.Source("This device cannot open PDF books yet."), error)
        }

    @Test
    fun `a status other than success is a failure that names the status`() =
        runTest {
            val transport = FakeHttpTransport { FakeHttpTransport.ok("denied", status = 403) }

            val error = (resolver(transport).resolve("src", "m1", "c1", book) as Outcome.Failure).error

            assertIs<AppError.Http>(error)
            assertEquals(403, error.status)
            assertTrue("403" in error.message)
        }

    @Test
    fun `a download that never answers is the network's failure`() =
        runTest {
            val transport = FakeHttpTransport { FakeHttpTransport.unreachable("offline") }

            val error = (resolver(transport).resolve("src", "m1", "c1", book) as Outcome.Failure).error

            assertEquals(AppError.Network("offline"), error)
        }

    @Test
    fun `an empty answer and a web page are not books`() =
        runTest {
            val html = "<html><body>Please log in</body></html>".encodeToByteArray()
            for ((index, body) in listOf(ByteArray(0), html).withIndex()) {
                val transport = FakeHttpTransport { FakeHttpTransport.bytes(body) }
                val outcome = resolver(transport).resolve("src", "m1", "c$index", book)
                assertIs<Outcome.Failure>(outcome, "case $index")
            }
        }

    @Test
    fun `a comic archive opens as its pictures in natural order and one with none is refused`() =
        runTest {
            val jpeg = { n: Int -> byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), n.toByte()) }
            val cbz = zipOf(mapOf("p10.jpg" to jpeg(10), "p2.jpg" to jpeg(2), "p1.jpg" to jpeg(1), "notes.txt" to byteArrayOf(1)))
            val transport = FakeHttpTransport { FakeHttpTransport.bytes(cbz) }
            val content =
                assertIs<Outcome.Success<moe.boundless.core.model.ChapterContent>>(
                    resolver(transport).resolve("src", "m", "c", book),
                ).value
            assertEquals(3, content.pages.size)
            assertNull(content.text)

            val empty = FakeHttpTransport { FakeHttpTransport.bytes(zipOf(mapOf("notes.txt" to byteArrayOf(1)))) }
            assertIs<Outcome.Failure>(resolver(empty).resolve("src", "m", "c2", book))
        }

    private fun pictureEpub(pages: Int): ByteArray {
        val manifest = StringBuilder()
        val spine = StringBuilder()
        val entries = LinkedHashMap<String, ByteArray>()
        entries["META-INF/container.xml"] =
            """<container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>""".encodeToByteArray()
        for (n in 1..pages) {
            manifest.append("""<item id="p$n" href="p$n.xhtml" media-type="application/xhtml+xml"/>""")
            manifest.append("""<item id="i$n" href="images/p$n.jpg" media-type="image/jpeg"/>""")
            spine.append("""<itemref idref="p$n"/>""")
            entries["OEBPS/p$n.xhtml"] = page("""<div><img src="images/p$n.jpg"/></div>""").encodeToByteArray()
            entries["OEBPS/images/p$n.jpg"] = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), n.toByte())
        }
        entries["OEBPS/content.opf"] =
            (
                """<package xmlns="http://www.idpf.org/2007/opf" version="3.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">""" +
                    """<dc:title>Picture Book</dc:title></metadata><manifest>$manifest</manifest><spine>$spine</spine></package>"""
            ).encodeToByteArray()
        return zipOf(entries)
    }

    @Test
    fun `an epub made only of pictures opens as pages in order and is kept on disk`() =
        runTest {
            var asked = 0
            val transport =
                FakeHttpTransport {
                    asked++
                    FakeHttpTransport.bytes(pictureEpub(6))
                }
            val resolver = resolver(transport)

            val first = assertIs<Outcome.Success<moe.boundless.core.model.ChapterContent>>(resolver.resolve("src", "m1", "c1", book)).value
            assertNull(first.text)
            assertEquals(6, first.pages.size)
            assertEquals((1..6).map { "page-0000$it.jpg" }, first.pages.map { it.substringAfterLast('/') })

            val again = assertIs<Outcome.Success<moe.boundless.core.model.ChapterContent>>(resolver.resolve("src", "m1", "c1", book)).value
            assertEquals(first.pages, again.pages)
            assertEquals(1, asked)
        }

    @Test
    fun `an epub with no readable text is refused`() =
        runTest {
            val empty = epub(mapOf("a.xhtml" to page("")))
            val transport = FakeHttpTransport { FakeHttpTransport.bytes(empty) }

            assertIs<Outcome.Failure>(resolver(transport).resolve("src", "m1", "c1", book))
        }

    @Test
    fun `a book older than two weeks is cleared the next time any book is opened`() =
        runTest {
            val transport = FakeHttpTransport { FakeHttpTransport.bytes(twoChapters) }
            resolver(transport).resolve("src", "m1", "old", book)
            assertEquals(1, fileSystem.list(root).size)

            now += 15L * 24 * 60 * 60 * 1000
            resolver(transport).resolve("src", "m1", "new", book)

            assertEquals(1, fileSystem.list(root).size)
            assertFalse(fileSystem.list(root).any { fileSystem.read(it / "done.txt") { readUtf8() }.isEmpty() })
        }
}
