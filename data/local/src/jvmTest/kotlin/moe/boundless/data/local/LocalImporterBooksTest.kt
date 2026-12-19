package moe.boundless.data.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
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
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

/** Books are whole titles: an EPUB is a chapter per chapter it has, and books picked together are a title each. */
class LocalImporterBooksTest {
    private val fileSystem = FileSystem.SYSTEM
    private val temp: Path = Files.createTempDirectory("boundless-books").toString().toPath()
    private val picks: Path = temp / "picked"
    private val root: Path = temp / "local_imports"
    private val log = InMemoryErrorLog()
    private val library: LocalLibrary =
        SqlLocalLibrary(BoundlessDatabase(createInMemoryDriver()), TestDispatcherProvider(Dispatchers.Unconfined))
    private val files = LocalFiles(root, fileSystem)
    private var counter = 0
    private val importer =
        DefaultLocalImporter(
            fileSystem = fileSystem,
            files = files,
            library = library,
            covers = LocalCovers(fileSystem, files, library, null),
            pdf = null,
            rar = null,
            clock = FixedClock,
            dispatchers = TestDispatcherProvider(Dispatchers.Unconfined),
            errorLog = log,
            newId = { "id${counter++}" },
        )

    init {
        fileSystem.createDirectories(picks)
    }

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(temp)
    }

    private object FixedClock : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(1_000_000)
    }

    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(60) { it.toByte() }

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

    private val threeChapters =
        mapOf(
            "a.xhtml" to page("<h1>Gate</h1><p>${words("alpha")}</p>"),
            "b.xhtml" to page("<h1>Road</h1><p>${words("beta")}</p>"),
            "c.xhtml" to page("<h1>Home</h1><p>${words("gamma")}</p>"),
        )

    private fun epubBytes(
        docs: Map<String, String>,
        title: String = "Sample Book",
        author: String = "An Author",
        encrypted: Boolean = false,
        nav: List<Pair<String, String>>? = null,
        cover: Boolean = false,
    ): ByteArray {
        val manifest = StringBuilder()
        val spine = StringBuilder()
        docs.keys.forEachIndexed { i, name ->
            manifest.append("""<item id="d$i" href="$name" media-type="application/xhtml+xml"/>""")
            spine.append("""<itemref idref="d$i"/>""")
        }
        if (nav != null) {
            manifest.append("""<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""")
            spine.append("""<itemref idref="nav" linear="no"/>""")
        }
        if (cover) manifest.append("""<item id="cv" href="cover.jpg" media-type="image/jpeg" properties="cover-image"/>""")
        val entries = LinkedHashMap<String, ByteArray>()
        entries["META-INF/container.xml"] =
            """<container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>""".encodeToByteArray()
        if (encrypted) entries["META-INF/encryption.xml"] = "<encryption/>".encodeToByteArray()
        entries["OEBPS/content.opf"] =
            (
                """<package xmlns="http://www.idpf.org/2007/opf" version="3.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">""" +
                    """<dc:title>$title</dc:title><dc:creator>$author</dc:creator></metadata>""" +
                    """<manifest>$manifest</manifest><spine>$spine</spine></package>"""
            ).encodeToByteArray()
        for ((name, text) in docs) entries["OEBPS/$name"] = text.encodeToByteArray()
        if (nav != null) {
            entries["OEBPS/nav.xhtml"] =
                (
                    """<html xmlns:epub="http://www.idpf.org/2007/ops"><body><nav epub:type="toc"><h1>Table of Contents</h1><ol>""" +
                        nav.joinToString("") { (t, h) -> """<li><a href="$h">$t</a></li>""" } +
                        "</ol></nav></body></html>"
                ).encodeToByteArray()
        }
        if (cover) entries["OEBPS/cover.jpg"] = jpeg
        return zipOf(entries)
    }

    private fun pick(
        name: String,
        bytes: ByteArray,
    ): PickedFile {
        val path = picks / name
        fileSystem.write(path) { write(bytes) }
        return PickedFile(name, path)
    }

    private fun book(
        name: String,
        docs: Map<String, String> = threeChapters,
        title: String = "Sample Book",
        author: String = "An Author",
        encrypted: Boolean = false,
        nav: List<Pair<String, String>>? = null,
        cover: Boolean = false,
    ) = pick(name, epubBytes(docs, title, author, encrypted, nav, cover))

    private suspend fun ok(
        vararg picked: PickedFile,
        target: ImportTarget = ImportTarget.NewTitle("Typed Title"),
    ): ImportReport = assertIs<Outcome.Success<ImportReport>>(importer.import(picked.toList(), target)).value

    private suspend fun failure(
        vararg picked: PickedFile,
        target: ImportTarget = ImportTarget.NewTitle("Typed Title"),
    ): String = (assertIs<Outcome.Failure>(importer.import(picked.toList(), target)).error as AppError.InvalidInput).message

    private fun body(
        seriesId: String,
        chapter: ImportedChapter,
    ) = fileSystem.read(files.chapterDir(seriesId, chapter.id) / "body.txt") { readUtf8() }

    @Test
    fun `one epub becomes one title with a chapter for each chapter the book has`() =
        runTest {
            val report =
                ok(book("book.epub", nav = listOf("The Gate" to "a.xhtml", "The Road" to "b.xhtml", "The Home" to "c.xhtml"), cover = true))
            assertEquals(listOf(report.seriesId), report.seriesIds)
            assertEquals(1, report.imported)

            val series = assertNotNull(library.series(report.seriesId))
            assertEquals("Typed Title", series.title)
            assertEquals(LocalMedium.Novel, series.medium)
            assertEquals("An Author", series.author)
            assertEquals("cover.jpg", series.coverFile)

            val chapters = library.chapters(report.seriesId)
            assertEquals(listOf("The Gate", "The Road", "The Home"), chapters.map { it.title })
            assertEquals(listOf(1.0, 2.0, 3.0), chapters.map { it.number })
            assertTrue(chapters.all { it.isProse && it.format == ImportedFormat.Epub && it.sourceFileName == "book.epub" })
            assertTrue("beta" in body(report.seriesId, chapters[1]))
            assertFalse("alpha" in body(report.seriesId, chapters[1]))
            assertFalse("Table of Contents" in chapters.joinToString { body(report.seriesId, it) })
        }

    @Test
    fun `chapter ids never collide, so every body is its own`() =
        runTest {
            val report = ok(book("book.epub"))
            val chapters = library.chapters(report.seriesId)
            assertEquals(3, chapters.map { it.id }.toSet().size)
            assertEquals(3, chapters.map { files.chapterDir(report.seriesId, it.id) }.toSet().size)
        }

    @Test
    fun `several books picked together are each their own title, named by the book`() =
        runTest {
            val report =
                ok(
                    book("zed.epub", title = "Zed Book"),
                    book(
                        "alpha.epub",
                        docs =
                            mapOf(
                                "x.xhtml" to page("<h1>Only</h1><p>${words("x")}</p>"),
                                "y.xhtml" to page("<h1>Two</h1><p>${words("y")}</p>"),
                            ),
                        title = "Alpha Book",
                        author = "Second Author",
                    ),
                )
            assertEquals(2, report.seriesIds.size)
            assertEquals(2, report.imported)

            val all = library.allSeries()
            val alpha = all.single { it.title == "Alpha Book" }
            val zed = all.single { it.title == "Zed Book" }
            assertEquals("Second Author", alpha.author)
            assertFalse(all.any { it.title == "Typed Title" })
            assertEquals(3, library.chapters(zed.id).size)
            assertEquals(2, library.chapters(alpha.id).size)
            // Natural order by file name puts alpha.epub first, and the report names that title first.
            assertEquals(alpha.id, report.seriesId)
            assertEquals(listOf(alpha.id, zed.id), report.seriesIds)
        }

    @Test
    fun `a book with no title of its own is named by its file`() =
        runTest {
            ok(book("Some_Nameless-Book.epub", title = ""), book("other.epub", title = "Other"))
            assertTrue(library.allSeries().any { it.title == "Some Nameless Book" })
        }

    @Test
    fun `picked into an existing title, books add their chapters to it`() =
        runTest {
            val first = ok(book("one.epub"))
            val again = ok(book("two.epub"), book("three.epub"), target = ImportTarget.ExistingTitle(first.seriesId))
            assertEquals(first.seriesId, again.seriesId)
            assertEquals(listOf(first.seriesId), again.seriesIds)
            assertEquals(1, library.allSeries().size)
            assertEquals((1..9).map { it.toDouble() }, library.chapters(first.seriesId).map { it.number })
        }

    @Test
    fun `books and a text file picked together keep the typed title for the text`() =
        runTest {
            val report =
                ok(book("a.epub", title = "Book A"), book("b.epub", title = "Book B"), pick("notes.txt", "Some notes.".encodeToByteArray()))
            assertEquals(3, report.seriesIds.size)
            val all = library.allSeries()
            assertEquals(1, library.chapters(all.single { it.title == "Typed Title" }.id).size)
            assertTrue(all.any { it.title == "Book A" } && all.any { it.title == "Book B" })
        }

    @Test
    fun `a book with a single chapter keeps the books own name`() =
        runTest {
            val report = ok(book("story.epub", docs = mapOf("a.xhtml" to page("<p>${words("alpha", 40)}</p>")), title = "Short Story"))
            val chapter = library.chapters(report.seriesId).single()
            assertEquals("Short Story", chapter.title)
        }

    @Test
    fun `one unreadable book does not stop the others`() =
        runTest {
            val seen = ArrayList<Pair<Int, Int>>()
            val outcome =
                importer.import(
                    listOf(book("a.epub", title = "Good A"), book("b-drm.epub", encrypted = true), book("c.epub", title = "Good B")),
                    ImportTarget.NewTitle("x"),
                ) { done, total -> seen += done to total }
            val report = assertIs<Outcome.Success<ImportReport>>(outcome).value
            assertEquals(setOf("Good A", "Good B"), library.allSeries().map { it.title }.toSet())
            assertEquals(2, report.imported)
            assertEquals(listOf("b-drm.epub"), report.skipped.map { it.name })
            assertEquals("This EPUB is copy-protected and can't be imported.", report.skipped.single().reason)
            assertEquals(listOf(1 to 3, 2 to 3, 3 to 3), seen)
        }

    @Test
    fun `a pick where every book fails says why and leaves nothing behind`() =
        runTest {
            assertEquals(
                "This EPUB is copy-protected and can't be imported.",
                failure(book("x.epub", encrypted = true), book("y.epub", encrypted = true)),
            )
            assertTrue(library.allSeries().isEmpty())
            assertFalse(fileSystem.exists(root) && fileSystem.list(root).isNotEmpty())
        }

    @Test
    fun `a copy protected single book fails and leaves nothing behind`() =
        runTest {
            assertEquals("This EPUB is copy-protected and can't be imported.", failure(book("drm.epub", encrypted = true)))
            assertTrue(library.allSeries().isEmpty())
        }

    @Test
    fun `progress counts files, not chapters`() =
        runTest {
            val seen = ArrayList<Pair<Int, Int>>()
            importer.import(
                listOf(book("p1.epub", title = "P1"), book("p2.epub", title = "P2")),
                ImportTarget.NewTitle("x"),
            ) { done, total ->
                seen += done to total
            }
            assertEquals(listOf(1 to 2, 2 to 2), seen)
        }

    @Test
    fun `a watched folder keeps one file as one chapter`() =
        runTest {
            val file =
                book(
                    "folder.epub",
                    docs = threeChapters,
                    title = "Folder Book",
                    nav =
                        listOf(
                            "The Gate" to "a.xhtml",
                            "The Road" to "b.xhtml",
                        ),
                )
            val result =
                importer.importChapter(ChapterSource.File(file.name, file.path), "series", "chapter", 3.0, LocalMedium.Novel)
            assertEquals("Folder Book", result.chapter.title)
            assertEquals(3.0, result.chapter.number)
            assertEquals(ImportedFormat.Epub, result.chapter.format)
            val text = fileSystem.read(files.chapterDir("series", "chapter") / "body.txt") { readUtf8() }
            assertTrue(text.indexOf("alpha") in 0 until text.indexOf("beta"))
            assertFalse("Table of Contents" in text)
        }

    @Test
    fun `a folder of books makes a title for each book`() =
        runTest {
            val dir = temp / "shelf"
            fileSystem.createDirectories(dir)
            fileSystem.write(dir / "one.epub") { write(epubBytes(threeChapters, title = "Book One")) }
            fileSystem.write(dir / "two.epub") { write(epubBytes(threeChapters, title = "Book Two")) }
            val outcome = importer.importFolder(PickedFolder("Shelf", dir), ImportTarget.NewTitle("Shelf"))
            val report = assertIs<Outcome.Success<ImportReport>>(outcome).value
            assertEquals(2, report.seriesIds.size)
            assertEquals(setOf("Book One", "Book Two"), library.allSeries().map { it.title }.toSet())
        }

    @Test
    fun `an epub with no readable text is refused with a sentence`() =
        runTest {
            assertEquals(
                "This EPUB has no readable text.",
                failure(book("empty.epub", docs = mapOf("a.xhtml" to page("")))),
            )
        }

    @Test
    fun `books are told from other files by their extension`() {
        assertTrue(LocalTitles.isBookName("a.epub"))
        assertTrue(LocalTitles.isBookName("A.EPUB"))
        assertTrue(LocalTitles.isBookName("a.mobi"))
        assertTrue(LocalTitles.isBookName("a.azw3"))
        assertFalse(LocalTitles.isBookName("a.cbz"))
        assertFalse(LocalTitles.isBookName("a.txt"))
        assertFalse(LocalTitles.isBookName("epub"))
    }

    // A small real MOBI file: one stored text record, a title and an author.
    private fun mobiBytes(
        html: String,
        title: String,
        author: String = "A Writer",
    ): ByteArray {
        fun u16(value: Int) = byteArrayOf((value shr 8).toByte(), value.toByte())

        fun u32(value: Int) = byteArrayOf((value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())
        val headerLength = 232
        val exthStart = 16 + headerLength
        val authorBytes = author.encodeToByteArray()
        val exth = "EXTH".encodeToByteArray() + u32(12 + 8 + authorBytes.size) + u32(1) + u32(100) + u32(8 + authorBytes.size) + authorBytes
        val nameBytes = title.encodeToByteArray()
        val record0 = ByteArray(exthStart + exth.size + nameBytes.size)
        u16(1).copyInto(record0, 0)
        u16(1).copyInto(record0, 8)
        "MOBI".encodeToByteArray().copyInto(record0, 16)
        u32(headerLength).copyInto(record0, 20)
        u32(65001).copyInto(record0, 28)
        u32(exthStart + exth.size).copyInto(record0, 84)
        u32(nameBytes.size).copyInto(record0, 88)
        u32(6).copyInto(record0, 0x68)
        exth.copyInto(record0, exthStart)
        nameBytes.copyInto(record0, exthStart + exth.size)
        val text = html.encodeToByteArray()
        val head = ByteArray(78 + 2 * 8)
        "BOOKMOBI".encodeToByteArray().copyInto(head, 60)
        u16(2).copyInto(head, 76)
        u32(head.size).copyInto(head, 78)
        u32(head.size + record0.size).copyInto(head, 78 + 8)
        return head + record0 + text
    }

    private fun mobi(
        name: String,
        title: String,
    ) = pick(
        name,
        mobiBytes(
            "<html><body><h2>Gate</h2><p>${words("alpha")}</p><mbp:pagebreak/><h2>Road</h2><p>${words("beta")}</p></body></html>",
            title,
        ),
    )

    @Test
    fun `a mobi becomes a title with a chapter for each page break`() =
        runTest {
            val report = ok(mobi("book.mobi", "A Kindle Book"))
            val chapters = library.chapters(report.seriesId)
            assertEquals(listOf("Gate", "Road"), chapters.map { it.title })
            assertEquals(listOf(1.0, 2.0), chapters.map { it.number })
            assertTrue(chapters.all { it.format == ImportedFormat.Mobi && it.isProse })
            assertTrue("beta" in body(report.seriesId, chapters[1]))
            assertFalse("alpha" in body(report.seriesId, chapters[1]))
            assertEquals("A Writer", library.series(report.seriesId)?.author)
        }

    @Test
    fun `a mobi and an epub picked together are a title each`() =
        runTest {
            val report = ok(mobi("one.mobi", "Kindle Title"), book("two.epub", title = "Epub Title"))
            assertEquals(2, report.seriesIds.size)
            assertEquals(setOf("Kindle Title", "Epub Title"), library.allSeries().map { it.title }.toSet())
        }

    @Test
    fun `a mobi with no chapters of its own is one chapter named for the book`() =
        runTest {
            val report = ok(pick("plain.mobi", mobiBytes("<html><body><p>Only a little text.</p></body></html>", "Short Tale")))
            val chapter = library.chapters(report.seriesId).single()
            assertEquals("Short Tale", chapter.title)
            assertEquals("Only a little text.", body(report.seriesId, chapter))
        }

    // An EPUB of nothing but pictures: one spine document and one jpeg for each page, as a manga volume is made.
    private fun mangaBytes(
        title: String,
        pages: Int,
        nav: List<Pair<String, Int>>? = null,
    ): ByteArray {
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
            entries["OEBPS/images/p$n.jpg"] = jpeg + byteArrayOf(n.toByte())
        }
        if (nav != null) {
            manifest.append("""<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""")
            entries["OEBPS/nav.xhtml"] =
                (
                    """<html xmlns:epub="http://www.idpf.org/2007/ops"><body><nav epub:type="toc"><ol>""" +
                        nav.joinToString("") { (t, n) -> """<li><a href="p$n.xhtml">$t</a></li>""" } +
                        "</ol></nav></body></html>"
                ).encodeToByteArray()
        }
        entries["OEBPS/content.opf"] =
            (
                """<package xmlns="http://www.idpf.org/2007/opf" version="3.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">""" +
                    """<dc:title>$title</dc:title><dc:creator>A Mangaka</dc:creator></metadata>""" +
                    """<manifest>$manifest</manifest><spine>$spine</spine></package>"""
            ).encodeToByteArray()
        return zipOf(entries)
    }

    private fun manga(
        name: String,
        title: String = "Volume One",
        pages: Int = 8,
        nav: List<Pair<String, Int>>? = null,
    ) = pick(name, mangaBytes(title, pages, nav))

    @Test
    fun `an epub of pictures is a comic title with its pages on disk and a cover`() =
        runTest {
            val report = ok(manga("vol1.epub"))
            val series = assertNotNull(library.series(report.seriesId))
            assertEquals(LocalMedium.Comics, series.medium)
            assertEquals("A Mangaka", series.author)
            assertNotNull(series.coverFile)

            val chapter = library.chapters(report.seriesId).single()
            assertEquals("Volume One", chapter.title)
            assertEquals(ImportedFormat.Image, chapter.format)
            assertFalse(chapter.isProse)
            assertEquals(8, chapter.pageCount)
            val pages = files.pageFiles(files.chapterDir(report.seriesId, chapter.id))
            assertEquals((1..8).map { "0000${it}_p$it.jpg" }, pages.map { it.name })
            assertEquals(jpeg.size + 1, fileSystem.metadata(pages[2]).size?.toInt())
        }

    @Test
    fun `the contents of a picture epub become its chapters`() =
        runTest {
            val report =
                ok(manga("vol1.epub", pages = 20, nav = listOf("Cover" to 1, "Chapter 1" to 2, "Chapter 2" to 11, "Credits" to 20)))
            val chapters = library.chapters(report.seriesId)
            assertEquals(listOf("Chapter 1", "Chapter 2"), chapters.map { it.title })
            assertEquals(listOf(1.0, 2.0), chapters.map { it.number })
            // The credits page at the end joins the last chapter.
            assertEquals(listOf(10, 10), chapters.map { it.pageCount })
            assertTrue(chapters.none { it.isProse })
        }

    @Test
    fun `picture epubs picked together are a title each named by the book`() =
        runTest {
            val report = ok(manga("a.epub", title = "Series Volume One"), manga("b.epub", title = "Series Volume Two"))
            assertEquals(2, report.seriesIds.size)
            val all = library.allSeries()
            assertEquals(setOf("Series Volume One", "Series Volume Two"), all.map { it.title }.toSet())
            assertTrue(all.all { it.medium == LocalMedium.Comics })
        }

    @Test
    fun `a picture epub and a text epub cannot be imported together`() =
        runTest {
            assertEquals(
                "Comics and prose can't be imported together; pick one medium at a time.",
                failure(manga("a.epub"), book("b.epub")),
            )
        }

    @Test
    fun `the importer names the picked files that are made of pictures`() =
        runTest {
            val picked = listOf(manga("a.epub"), book("b.epub"), pick("c.txt", "hello".encodeToByteArray()))
            assertEquals(setOf("a.epub"), importer.pictureBooks(picked))
        }
}
