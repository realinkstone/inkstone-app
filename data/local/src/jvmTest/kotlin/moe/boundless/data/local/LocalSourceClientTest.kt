package moe.boundless.data.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SourceMedium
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class LocalSourceClientTest {
    private val fileSystem = FileSystem.SYSTEM
    private val temp: Path = Files.createTempDirectory("boundless-local-client").toString().toPath()
    private val root: Path = temp / "local_imports"
    private val library: LocalLibrary =
        SqlLocalLibrary(BoundlessDatabase(createInMemoryDriver()), TestDispatcherProvider(Dispatchers.Unconfined))
    private val files = LocalFiles(root, fileSystem)
    private val rendered = ArrayList<Int>()
    private val rasterizer =
        object : PdfRasterizer {
            override suspend fun pageCount(file: Path): Int? = 3

            override suspend fun renderPage(
                file: Path,
                pageNumber: Int,
                maxDimension: Int,
            ): ByteArray? {
                rendered += pageNumber
                return if (pageNumber ==
                    2
                ) {
                    null
                } else {
                    byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), pageNumber.toByte()) + ByteArray(40)
                }
            }
        }
    private var counter = 0

    private fun importer(pdf: PdfRasterizer? = null): LocalImporter =
        DefaultLocalImporter(
            fileSystem,
            files,
            library,
            LocalCovers(fileSystem, files, library, pdf),
            pdf,
            null,
            Clock.System,
            TestDispatcherProvider(Dispatchers.Unconfined),
            InMemoryErrorLog(),
            newId = { "id${counter++}" },
        )

    private fun client(pdf: PdfRasterizer? = null) = LocalSourceClient(library, files, fileSystem, pdf)

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(temp)
    }

    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(60)

    private fun pick(
        name: String,
        bytes: ByteArray,
    ): PickedFile {
        val path = temp / "picked" / name
        fileSystem.createDirectories(path.parent!!)
        fileSystem.write(path) { write(bytes) }
        return PickedFile(name, path)
    }

    private fun cbz(
        name: String,
        vararg pages: String,
    ): PickedFile {
        val out = java.io.ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for (page in pages) {
                zip.putNextEntry(ZipEntry(page))
                zip.write(jpeg)
                zip.closeEntry()
            }
        }
        return pick(name, out.toByteArray())
    }

    private suspend fun importComic(): String =
        (
            importer().import(
                listOf(cbz("Chapter 2.cbz", "10.jpg", "2.jpg"), cbz("Chapter 1.cbz", "1.jpg")),
                ImportTarget.NewTitle("My Comic"),
            ) as Outcome.Success
        ).value.seriesId

    @Test
    fun `details carry the title, the author, the medium and a cover address the image loaders take`() =
        runTest {
            val id = importComic()
            val manga = (client().details(id) as Outcome.Success).value
            assertEquals("My Comic", manga.title)
            assertEquals(SourceMedium.Comics, manga.medium)
            assertEquals(2, manga.chapterCount)
            assertTrue(manga.completed)
            val cover = assertIs<String>(manga.image)
            assertTrue(cover.startsWith("file://" + root.toString()))
            assertTrue(fileSystem.exists(cover.removePrefix("file://").toPath()))
        }

    @Test
    fun `chapters come in reading order with the number and the time of the import`() =
        runTest {
            val id = importComic()
            val chapters = (client().chapters(id) as Outcome.Success).value
            assertEquals(listOf("Chapter 1", "Chapter 2"), chapters.map { it.name })
            assertEquals(listOf(1.0, 2.0), chapters.map { it.number })
            assertTrue(chapters.all { it.timeEpochMillis != null })
        }

    @Test
    fun `the pages of a comic chapter are its pictures as saved files in reading order`() =
        runTest {
            val id = importComic()
            val second = library.chapters(id).last()
            val content = (client().chapterPages(id, second.id) as Outcome.Success).value
            assertNull(content.text)
            assertEquals(listOf("2.jpg", "10.jpg"), content.pages.map { it.substringAfterLast('/') })
            assertTrue(content.pages.all { it.startsWith("file://") })
            assertFalse(content.scrambled)
        }

    @Test
    fun `a prose chapter gives its text and no pages`() =
        runTest {
            val id =
                (
                    importer().import(
                        listOf(pick("story.txt", "Once upon a time.".encodeToByteArray())),
                        ImportTarget.NewTitle("Story"),
                    ) as Outcome.Success
                ).value.seriesId
            val chapter = library.chapters(id).single()
            val content = (client().chapterPages(id, chapter.id) as Outcome.Success).value
            assertEquals("Once upon a time.", content.text)
            assertTrue(content.pages.isEmpty())
            assertEquals(SourceMedium.Novel, (client().details(id) as Outcome.Success).value.medium)
        }

    @Test
    fun `a title or chapter that is gone is not found`() =
        runTest {
            val id = importComic()
            assertEquals(AppError.NotFound("This imported title no longer exists."), (client().details("nobody") as Outcome.Failure).error)
            assertEquals(AppError.NotFound("This imported title no longer exists."), (client().chapters("nobody") as Outcome.Failure).error)
            assertEquals(
                AppError.NotFound("This chapter no longer exists."),
                (client().chapterPages(id, "nobody") as Outcome.Failure).error,
            )
        }

    @Test
    fun `local files has nothing to browse or search`() =
        runTest {
            val c = client()
            assertTrue(c.feeds.isEmpty())
            assertTrue(
                (
                    c.search(
                        moe.boundless.core.model
                            .SourceSearchQuery(),
                    ) as Outcome.Success
                ).value.results.isEmpty(),
            )
            assertNull((c.chapterDates("x") as Outcome.Success).value)
        }

    @Test
    fun `a pdf chapter draws each page once, keeps it, and leaves out a page that fails`() =
        runTest {
            val pdf = pick("book.pdf", "%PDF-1.4 content".encodeToByteArray())
            val id = (importer(rasterizer).import(listOf(pdf), ImportTarget.NewTitle("Book")) as Outcome.Success).value.seriesId
            val chapter = library.chapters(id).single()
            assertEquals(3, chapter.pageCount)
            assertEquals(ImportedFormat.Pdf, chapter.format)
            rendered.clear()

            val first = (client(rasterizer).chapterPages(id, chapter.id) as Outcome.Success).value
            assertEquals(listOf("page-0001.jpg", "page-0003.jpg"), first.pages.map { it.substringAfterLast('/') })
            // The cover pass at import already drew page 1.
            assertEquals(listOf(2, 3), rendered)
            rendered.clear()

            client(rasterizer).chapterPages(id, chapter.id)
            // The drawn pages are on disk, so only the one that failed is tried again.
            assertEquals(listOf(2), rendered)
        }

    // A rasterizer for a book of [pages] pages: [broken] pages fail, [free] is what the device has left.
    private fun book(
        pages: Int,
        broken: Set<Int> = emptySet(),
        free: Long? = null,
    ) = object : PdfRasterizer {
        override suspend fun pageCount(file: Path): Int? = pages

        override suspend fun renderPage(
            file: Path,
            pageNumber: Int,
            maxDimension: Int,
        ): ByteArray? {
            rendered += pageNumber
            return if (pageNumber in broken) null else byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1) + ByteArray(40)
        }

        override fun freeBytes(file: Path): Long? = free
    }

    private suspend fun importBook(pdf: PdfRasterizer): Pair<String, String> {
        val file = pick("big.pdf", "%PDF-1.4 content".encodeToByteArray())
        val id = (importer(pdf).import(listOf(file), ImportTarget.NewTitle("Big")) as Outcome.Success).value.seriesId
        return id to library.chapters(id).single().id
    }

    @Test
    fun `a pdf whose last draw never ended is left alone and the reader can try again`() =
        runTest {
            val pdf = book(pages = 6)
            val (id, chapter) = importBook(pdf)
            val dir = files.chapterDir(id, chapter)
            fileSystem.write(dir / ".drawing") { writeUtf8("") }
            rendered.clear()
            val log = InMemoryErrorLog()

            val first = (LocalSourceClient(library, files, fileSystem, pdf, log).chapterPages(id, chapter) as Outcome.Success).value
            assertTrue(rendered.isEmpty(), "the pages are not drawn again after the app was killed in the middle of one")
            assertEquals(listOf("page-0001.jpg"), first.pages.map { it.substringAfterLast('/') }, "what was drawn stays")
            assertTrue(
                log.entries
                    .single()
                    .message
                    .contains("stopped the app"),
            )
            assertFalse(fileSystem.exists(dir / ".drawing"))

            val retry =
                (
                    LocalSourceClient(
                        library,
                        files,
                        fileSystem,
                        pdf,
                        log,
                    ).chapterPages(id, chapter, bypassCache = true) as Outcome.Success
                ).value
            assertEquals(6, retry.pages.size)
            assertEquals(listOf(2, 3, 4, 5, 6), rendered)
            assertFalse(fileSystem.exists(dir / ".drawing"), "the marker is gone once a draw ends")
        }

    @Test
    fun `drawing stops before the device is full and says so`() =
        runTest {
            val (id, chapter) = importBook(book(pages = 6))
            // The device filled up after the import: only the drawing sees how little is left.
            val pdf = book(pages = 6, free = 10L * 1024 * 1024)
            rendered.clear()
            val log = InMemoryErrorLog()

            val content = (LocalSourceClient(library, files, fileSystem, pdf, log).chapterPages(id, chapter) as Outcome.Success).value
            assertTrue(rendered.isEmpty())
            assertEquals(1, content.pages.size, "only the cover pass page exists")
            val said = log.entries.single()
            assertEquals(moe.boundless.core.common.LogLevel.Warning, said.level)
            assertTrue(said.message.contains("not enough free storage"))
            assertFalse(fileSystem.exists(files.chapterDir(id, chapter) / ".drawing"))
        }

    @Test
    fun `a run of pages that will not draw ends the pass`() =
        runTest {
            val pdf = book(pages = 12, broken = (2..12).toSet())
            val (id, chapter) = importBook(pdf)
            rendered.clear()
            val log = InMemoryErrorLog()

            val content = (LocalSourceClient(library, files, fileSystem, pdf, log).chapterPages(id, chapter) as Outcome.Success).value
            assertEquals(listOf(2, 3, 4, 5, 6), rendered, "five failures in a row and it stops")
            assertEquals(1, content.pages.size)
            assertTrue(
                log.entries
                    .single()
                    .message
                    .contains("5 pages in a row"),
            )
        }

    @Test
    fun `a pdf that does not fit on the device is refused before it is copied`() =
        runTest {
            val file = pick("huge.pdf", "%PDF-1.4 content".encodeToByteArray())
            val result = importer(book(pages = 4, free = 100L * 1024 * 1024)).import(listOf(file), ImportTarget.NewTitle("Huge"))
            val said =
                when (result) {
                    is Outcome.Failure -> result.error.message
                    is Outcome.Success -> result.value.skipped.joinToString { it.reason }
                }
            assertTrue(said.contains("not enough free storage"), said)
        }

    @Test
    fun `a pdf without a rasterizer has no pages to show`() =
        runTest {
            val pdf = pick("book.pdf", "%PDF-1.4 content".encodeToByteArray())
            val id = (importer(rasterizer).import(listOf(pdf), ImportTarget.NewTitle("Book")) as Outcome.Success).value.seriesId
            val chapter = library.chapters(id).single()
            assertTrue((client(null).chapterPages(id, chapter.id) as Outcome.Success).value.pages.isEmpty())
        }

    @Test
    fun `the built in record appears only once something was imported`() =
        runTest {
            val built = LocalBuiltInSource(library, client())
            assertTrue(built.records.first().isEmpty())
            importComic()
            val record = built.records.first().single()
            assertEquals("local", record.id)
            assertTrue(record.builtIn)
            assertEquals("Local Files", record.name)
            assertEquals(client().sourceId, record.id)
            assertEquals(null, built.clientFor("other"))
        }

    @Test
    fun `a book with far too much text fails with a sentence and is logged, not read into memory`() =
        runTest {
            val log = InMemoryErrorLog()
            val id =
                (
                    importer().import(
                        listOf(pick("novel.txt", "Chapter one.".encodeToByteArray())),
                        ImportTarget.NewTitle("Novel"),
                    ) as Outcome.Success
                ).value.seriesId
            val chapter = library.chapters(id).single()
            val body = files.chapterDir(id, chapter.id) / DefaultLocalImporter.BODY_FILE
            // A sparse file of 65 MB: the size is what the check reads.
            java.io.RandomAccessFile(body.toFile(), "rw").use { it.setLength(65L * 1024 * 1024) }

            val result = LocalSourceClient(library, files, fileSystem, null, log).chapterPages(id, chapter.id)

            assertTrue(assertIs<Outcome.Failure>(result).error.message.contains("MB of text"))
            assertTrue(log.entries.any { it.message.contains("too large") })
        }
}
