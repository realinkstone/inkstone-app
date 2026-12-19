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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class LocalImporterTest {
    private val fileSystem = FileSystem.SYSTEM
    private val temp: Path = Files.createTempDirectory("boundless-local").toString().toPath()
    private val picks: Path = temp / "picked"
    private val root: Path = temp / "local_imports"
    private val log = InMemoryErrorLog()
    private val library: LocalLibrary =
        SqlLocalLibrary(BoundlessDatabase(createInMemoryDriver()), TestDispatcherProvider(Dispatchers.Unconfined))
    private val files = LocalFiles(root, fileSystem)
    private var counter = 0
    private val importer: LocalImporter =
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

    private fun pick(
        name: String,
        bytes: ByteArray,
    ): PickedFile {
        val path = picks / name
        fileSystem.write(path) { write(bytes) }
        return PickedFile(name, path)
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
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

    private fun cbz(
        name: String,
        vararg pages: String,
        extra: Array<Pair<String, ByteArray>> = emptyArray(),
    ) = pick(name, zipOf(*(pages.map { it to jpeg } + extra).toTypedArray()))

    private fun epub(
        name: String,
        title: String = "The Book",
    ): PickedFile {
        val container = """<container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>"""
        val opf =
            """<package><metadata xmlns:dc="x"><dc:title>$title</dc:title><dc:creator>Writer</dc:creator><dc:description>Blurb.</dc:description></metadata>
               <manifest><item id="a" href="a.xhtml"/><item id="b" href="b.xhtml"/><item id="cv" href="cover.jpg" media-type="image/jpeg" properties="cover-image"/></manifest>
               <spine><itemref idref="a"/><itemref idref="b"/></spine></package>"""
        return pick(
            name,
            zipOf(
                "META-INF/container.xml" to container.encodeToByteArray(),
                "OEBPS/content.opf" to opf.encodeToByteArray(),
                "OEBPS/a.xhtml" to "<html><body><h1>First</h1><p>One.</p></body></html>".encodeToByteArray(),
                "OEBPS/b.xhtml" to "<html><body><h1>Second</h1><p>Two.</p></body></html>".encodeToByteArray(),
                "OEBPS/cover.jpg" to jpeg,
            ),
        )
    }

    private suspend fun ok(
        vararg picked: PickedFile,
        target: ImportTarget = ImportTarget.NewTitle("A Title"),
    ): ImportReport = assertIs<Outcome.Success<ImportReport>>(importer.import(picked.toList(), target)).value

    private suspend fun failure(
        vararg picked: PickedFile,
        target: ImportTarget = ImportTarget.NewTitle("A Title"),
    ): String = (assertIs<Outcome.Failure>(importer.import(picked.toList(), target)).error as AppError.InvalidInput).message

    @Test
    fun `a comic archive becomes a title with one chapter whose pages are its pictures in reading order`() =
        kotlinx.coroutines.test.runTest {
            val report = ok(cbz("Chapter 1.cbz", "p10.jpg", "p2.jpg", "p1.jpg"))

            val series = assertNotNull(library.series(report.seriesId))
            assertEquals("A Title", series.title)
            assertEquals(LocalMedium.Comics, series.medium)
            val chapter = library.chapters(report.seriesId).single()
            assertEquals("Chapter 1", chapter.title)
            assertEquals(ImportedFormat.Cbz, chapter.format)
            assertEquals(3, chapter.pageCount)
            assertEquals(1.0, chapter.number)
            assertFalse(chapter.isProse)
            val pages = files.pageFiles(files.chapterDir(report.seriesId, chapter.id))
            assertEquals(listOf("p1.jpg", "p2.jpg", "p10.jpg"), pages.map { it.name })
        }

    @Test
    fun `pages in folders and the cruft beside them are told apart`() =
        runTest {
            val report =
                ok(
                    cbz(
                        "ch.cbz",
                        "scans/002.jpg",
                        "scans/001.jpg",
                        "__MACOSX/scans/._001.jpg",
                        ".hidden.jpg",
                        extra = arrayOf("Thumbs.db" to byteArrayOf(1), "notes.txt" to byteArrayOf(2)),
                    ),
                )
            val chapter = library.chapters(report.seriesId).single()
            assertEquals(2, chapter.pageCount)
            val dir = files.chapterDir(report.seriesId, chapter.id)
            assertEquals(listOf("scans/001.jpg", "scans/002.jpg"), files.pageFiles(dir).map { it.relativeTo(dir).toString() })
            assertFalse(fileSystem.exists(dir / "__MACOSX"))
        }

    @Test
    fun `comic info gives the chapter title, the author and the summary and picks the cover page`() =
        runTest {
            val info =
                """<ComicInfo><Title>The Start</Title><Writer>Kim</Writer><Summary>A painter.</Summary><Pages>""" +
                    """<Page Image="1" Type="FrontCover"/></Pages></ComicInfo>"""
            val report = ok(cbz("a.cbz", "001.jpg", "002.jpg", extra = arrayOf("ComicInfo.xml" to info.encodeToByteArray())))
            val series = assertNotNull(library.series(report.seriesId))
            assertEquals("Kim", series.author)
            assertEquals("A painter.", series.summary)
            assertEquals("The Start", library.chapters(report.seriesId).single().title)
            assertEquals("cover.jpg", series.coverFile)
        }

    @Test
    fun `files are numbered in natural name order whatever order they were picked in`() =
        runTest {
            val report = ok(cbz("Vol 10.cbz", "1.jpg"), cbz("Vol 2.cbz", "1.jpg"), cbz("Vol 1.cbz", "1.jpg"))
            val chapters = library.chapters(report.seriesId)
            assertEquals(listOf("Vol 1", "Vol 2", "Vol 10"), chapters.map { it.title })
            assertEquals(listOf(1.0, 2.0, 3.0), chapters.map { it.number })
        }

    @Test
    fun `files added to a title follow its last chapter`() =
        runTest {
            val first = ok(cbz("a.cbz", "1.jpg"), cbz("b.cbz", "1.jpg"))
            val more = ok(cbz("c.cbz", "1.jpg"), target = ImportTarget.ExistingTitle(first.seriesId))
            assertEquals(first.seriesId, more.seriesId)
            assertEquals(listOf(1.0, 2.0, 3.0), library.chapters(first.seriesId).map { it.number })
        }

    @Test
    fun `comics and prose cannot be mixed, nor added to a title of the other medium`() =
        runTest {
            assertEquals(
                "Comics and prose can't be imported together; pick one medium at a time.",
                failure(cbz("a.cbz", "1.jpg"), pick("b.txt", "hi".encodeToByteArray())),
            )
            val comic = ok(cbz("a.cbz", "1.jpg"))
            assertEquals(
                "This title is a comic; pick matching files to add to it.",
                failure(pick("b.txt", "hi".encodeToByteArray()), target = ImportTarget.ExistingTitle(comic.seriesId)),
            )
            assertEquals("That title no longer exists.", failure(cbz("z.cbz", "1.jpg"), target = ImportTarget.ExistingTitle("nobody")))
        }

    @Test
    fun `an epub becomes a title with a chapter for each chapter it has and gives the title its details`() =
        runTest {
            val report = ok(epub("novel.epub"))
            val series = assertNotNull(library.series(report.seriesId))
            assertEquals(LocalMedium.Novel, series.medium)
            assertEquals("Writer", series.author)
            assertEquals("Blurb.", series.summary)
            // The two short documents each open with a heading of their own, so they are two chapters.
            val chapters = library.chapters(report.seriesId)
            assertEquals(listOf("First", "Second"), chapters.map { it.title })
            assertEquals(listOf(1.0, 2.0), chapters.map { it.number })
            assertTrue(chapters.all { it.isProse && it.pageCount == null && it.format == ImportedFormat.Epub })
            val bodies = chapters.map { fileSystem.read(files.chapterDir(report.seriesId, it.id) / "body.txt") { readUtf8() } }
            assertEquals(listOf("First\n\nOne.", "Second\n\nTwo."), bodies)
            assertEquals("cover.jpg", series.coverFile)
        }

    @Test
    fun `text and markdown files are prose chapters named for their files`() =
        runTest {
            val report =
                ok(pick("My_Story-part-1.txt", "plain text".encodeToByteArray()), pick("notes.md", "# Heading\nbody".encodeToByteArray()))
            val chapters = library.chapters(report.seriesId)
            assertEquals(listOf("My Story part 1", "notes"), chapters.map { it.title })
            val dir = files.chapterDir(report.seriesId, chapters[1].id)
            assertEquals("Heading\nbody", fileSystem.read(dir / "body.txt") { readUtf8() })
        }

    @Test
    fun `a single picture is a one page chapter`() =
        runTest {
            val report = ok(pick("splash.jpg", jpeg))
            val chapter = library.chapters(report.seriesId).single()
            assertEquals(ImportedFormat.Image, chapter.format)
            assertEquals(1, chapter.pageCount)
            assertEquals(listOf("splash.jpg"), files.pageFiles(files.chapterDir(report.seriesId, chapter.id)).map { it.name })
            assertEquals("cover.jpg", library.series(report.seriesId)?.coverFile)
        }

    @Test
    fun `a file that cannot be imported is skipped and reported while the rest go in`() =
        runTest {
            val report =
                ok(
                    cbz("good.cbz", "1.jpg"),
                    pick("mystery.bin", byteArrayOf(1, 2, 3, 4)),
                    pick("book.rar", "Rar!\u001A\u0007\u0000....".encodeToByteArray()),
                    pick("doc.pdf", "%PDF-1.4 ...".encodeToByteArray()),
                )
            assertEquals(1, report.imported)
            assertEquals(
                mapOf(
                    "mystery.bin" to "This type of file isn't supported.",
                    "book.rar" to "CBR (RAR) files can't be imported yet. Convert it to CBZ first.",
                    "doc.pdf" to "PDF files can't be imported on this device.",
                ),
                report.skipped.associate { it.name to it.reason },
            )
        }

    @Test
    fun `a pick with nothing importable fails and leaves nothing behind`() =
        runTest {
            assertTrue(failure(pick("mystery.bin", byteArrayOf(1, 2, 3, 4))).startsWith("None of the picked files are a supported format"))
            assertTrue(library.allSeries().isEmpty())
            assertEquals("No files to import.", failure())
        }

    @Test
    fun `an archive entry that climbs out of its folder cannot write outside it`() =
        runTest {
            val evil = pick("evil.cbz", zipOf("../escape.jpg" to jpeg, "a/../../escape2.jpg" to jpeg, "1.jpg" to jpeg))
            val report = ok(evil)
            assertEquals(1, report.imported)
            assertFalse(fileSystem.exists(temp / "escape.jpg"))
            assertFalse(fileSystem.exists(root / "escape.jpg"))
            assertFalse(fileSystem.exists(temp / "escape2.jpg"))
            // Whatever the entry was made into stays inside the chapter's own folder.
            val chapter = library.chapters(report.seriesId).single()
            val dir = files.chapterDir(report.seriesId, chapter.id)
            assertTrue(files.filesIn(dir).all { (_, path) -> path.toString().startsWith(dir.toString()) })
        }

    @Test
    fun `an archive with no pictures is refused with a sentence`() =
        runTest {
            val report = ok(cbz("good.cbz", "1.jpg"), pick("empty.cbz", zipOf("readme.txt" to byteArrayOf(1))))
            assertEquals("This archive has no pictures in it.", report.skipped.single().reason)
        }

    @Test
    fun `a cover is the page named like one before the first page`() =
        runTest {
            val report = ok(cbz("a.cbz", "001.jpg", "002.jpg", "cover.jpg", "back_cover.jpg"))
            val series = assertNotNull(library.series(report.seriesId))
            assertEquals("cover.jpg", series.coverFile)
            assertTrue(fileSystem.exists(files.coverFile(report.seriesId, "cover.jpg")))
        }

    @Test
    fun `a title with no pictures at all has no cover and is settled`() =
        runTest {
            val report = ok(pick("story.txt", "text".encodeToByteArray()))
            val series = assertNotNull(library.series(report.seriesId))
            assertNull(series.coverFile)
            assertEquals(LocalCovers.VERSION, series.coverCheckVersion)
        }

    @Test
    fun `removing a title removes its rows and its files`() =
        runTest {
            val report = ok(cbz("a.cbz", "1.jpg"), cbz("b.cbz", "1.jpg"))
            assertTrue(fileSystem.exists(files.seriesDir(report.seriesId)))
            library.removeSeries(report.seriesId)
            files.deleteSeries(report.seriesId)
            assertNull(library.series(report.seriesId))
            assertTrue(library.chapters(report.seriesId).isEmpty())
            assertFalse(fileSystem.exists(files.seriesDir(report.seriesId)))
        }

    @Test
    fun `progress is reported after every file`() =
        runTest {
            val seen = ArrayList<Pair<Int, Int>>()
            importer.import(
                listOf(cbz("a.cbz", "1.jpg"), cbz("b.cbz", "1.jpg"), pick("c.bin", byteArrayOf(9, 9, 9, 9))),
                ImportTarget.NewTitle("T"),
            ) { done, total ->
                seen +=
                    done to total
            }
            assertEquals(listOf(1 to 2, 2 to 2), seen)
        }

    @Test
    fun `totals and the library flow reflect what was imported`() =
        runTest {
            ok(cbz("a.cbz", "1.jpg", "2.jpg"))
            assertTrue(library.totalBytes() > 0)
            assertEquals(1, library.allSeries().size)
        }

    // ---- folders

    private fun folder(vararg entries: Pair<String, ByteArray>): PickedFolder {
        val dir = temp / "tree-${counter++}"
        for ((relative, bytes) in entries) {
            val path = dir / relative
            fileSystem.createDirectories(path.parent!!)
            fileSystem.write(path) { write(bytes) }
        }
        fileSystem.createDirectories(dir)
        return PickedFolder("My Series", dir)
    }

    private suspend fun okFolder(
        folder: PickedFolder,
        target: ImportTarget = ImportTarget.NewTitle("My Series"),
    ): ImportReport = assertIs<Outcome.Success<ImportReport>>(importer.importFolder(folder, target)).value

    @Test
    fun `each folder of pictures is a chapter in natural order of the folder names`() =
        runTest {
            val tree =
                folder(
                    "Chapter 10/2.jpg" to jpeg,
                    "Chapter 10/1.jpg" to jpeg,
                    "Chapter 2/1.jpg" to jpeg,
                    "Chapter 2/10.jpg" to jpeg,
                    "Chapter 2/2.jpg" to jpeg,
                )
            val report = okFolder(tree)

            val chapters = library.chapters(report.seriesId)
            assertEquals(listOf("Chapter 2", "Chapter 10"), chapters.map { it.title })
            assertEquals(listOf(3, 2), chapters.map { it.pageCount })
            assertEquals(listOf(1.0, 2.0), chapters.map { it.number })
            val dir = files.chapterDir(report.seriesId, chapters.first().id)
            assertEquals(listOf("00001_1.jpg", "00002_2.jpg", "00003_10.jpg"), files.pageFiles(dir).map { it.name })
        }

    @Test
    fun `a folder of loose pictures is one chapter named for the folder`() =
        runTest {
            val report = okFolder(folder("b.jpg" to jpeg, "a.jpg" to jpeg))
            val chapter = library.chapters(report.seriesId).single()
            assertEquals("My Series", chapter.title)
            assertEquals(2, chapter.pageCount)
            assertEquals(ImportedFormat.Image, chapter.format)
        }

    @Test
    fun `archives and books in a folder are chapters beside its picture folders`() =
        runTest {
            val tree =
                folder(
                    "Vol 1.cbz" to zipOf("1.jpg" to jpeg, "2.jpg" to jpeg),
                    "Vol 2/1.jpg" to jpeg,
                    "readme.nfo" to byteArrayOf(1, 2, 3),
                )
            val report = okFolder(tree)
            val chapters = library.chapters(report.seriesId)
            assertEquals(listOf("Vol 1", "Vol 2"), chapters.map { it.title })
            assertEquals(listOf(ImportedFormat.Cbz, ImportedFormat.Image), chapters.map { it.format })
            assertTrue(report.skipped.isEmpty())
        }

    @Test
    fun `a cover picture beside the chapters is the title cover and not a page`() =
        runTest {
            val tree = folder("cover.jpg" to jpeg, "Chapter 1/1.jpg" to jpeg)
            val report = okFolder(tree)
            assertEquals(1, library.chapters(report.seriesId).size)
            assertEquals(1, library.chapters(report.seriesId).single().pageCount)
            assertEquals("cover.jpg", assertNotNull(library.series(report.seriesId)).coverFile)
        }

    @Test
    fun `hidden folders and files are passed over`() =
        runTest {
            val report = okFolder(folder("Chapter 1/1.jpg" to jpeg, ".trash/1.jpg" to jpeg, "__MACOSX/Chapter 1/._1.jpg" to jpeg))
            assertEquals(1, library.chapters(report.seriesId).size)
        }

    @Test
    fun `folders add to an existing title after its last chapter`() =
        runTest {
            val first = ok(cbz("a.cbz", "1.jpg"))
            okFolder(folder("Next/1.jpg" to jpeg), ImportTarget.ExistingTitle(first.seriesId))
            assertEquals(listOf(1.0, 2.0), library.chapters(first.seriesId).map { it.number })
        }

    @Test
    fun `an empty folder is refused with a sentence`() =
        runTest {
            val outcome = importer.importFolder(folder("notes.nfo" to byteArrayOf(1)), ImportTarget.NewTitle("T"))
            assertEquals(
                "This folder has no comics or books in it.",
                (assertIs<Outcome.Failure>(outcome).error as AppError.InvalidInput).message,
            )
        }

    @Test
    fun `a temporary folder is deleted when the import is done`() =
        runTest {
            val tree = folder("Chapter 1/1.jpg" to jpeg)
            importer.importFolder(PickedFolder(tree.name, tree.path, temporary = true), ImportTarget.NewTitle("T"))
            assertFalse(fileSystem.exists(tree.path))
        }

    @Test
    fun `a folder the reader owns is left where it is`() =
        runTest {
            val tree = folder("Chapter 1/1.jpg" to jpeg)
            okFolder(tree)
            assertTrue(fileSystem.exists(tree.path / "Chapter 1" / "1.jpg"))
        }

    @Test
    fun `previewing a folder lists its chapters without importing anything`() =
        runTest {
            val preview = importer.previewFolder(folder("Chapter 2/1.jpg" to jpeg, "Chapter 1/1.jpg" to jpeg))
            assertEquals(listOf("Chapter 1", "Chapter 2"), preview.chapterNames)
            assertTrue(library.allSeries().isEmpty())
        }

    @Test
    fun `comic folders and prose files in one folder cannot be imported together`() =
        runTest {
            val outcome =
                importer.importFolder(
                    folder("Chapter 1/1.jpg" to jpeg, "story.txt" to "text".encodeToByteArray()),
                    ImportTarget.NewTitle("T"),
                )
            assertIs<Outcome.Failure>(outcome)
        }
}
