package moe.boundless.data.downloads.export

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import moe.boundless.core.model.downloads.NovelExportFormat
import moe.boundless.core.model.export.ExportChapter
import moe.boundless.core.model.export.ExportException
import moe.boundless.core.model.export.ExportJob
import moe.boundless.core.model.export.ExportMetadata
import moe.boundless.core.model.export.ExportStage
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

/** A platform that sets type with Java2D and writes a real PDF with one blank page for each page drawn. */
private class StandInPlatform(
    private val fileSystem: FileSystem,
) : BookPlatform {
    val typesetter = AwtTypesetter()
    var sink: StandInSink? = null

    override fun typesetter(language: String): BookTypesetter = typesetter

    override fun openDocument(
        target: String,
        info: BookDocumentInfo,
    ): BookPageSink = StandInSink(typesetter, fileSystem, target.toPath()).also { sink = it }
}

private class StandInSink(
    typesetter: AwtTypesetter,
    private val fileSystem: FileSystem,
    private val target: Path,
) : RecordingSink(typesetter) {
    var cancelledOnce = false

    override fun finish() {
        val sink = fileSystem.sink(target).buffer()
        val writer = PdfWriter(sink)
        repeat(pages.size) { writer.addPage(PdfImage(4, 6, "/DeviceGray", 8, "/DCTDecode", null, ByteArray(12))) }
        writer.finish(PdfInfo("stand in", null, null, 0L), emptyList(), rightToLeft = false)
        sink.close()
    }

    override fun cancel() {
        cancelledOnce = true
        fileSystem.delete(target, mustExist = false)
    }
}

class NovelPdfExportTest {
    private val fileSystem = FileSystem.SYSTEM
    private val root: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-novel-pdf-${Random.nextLong().toULong()}"
    private val clock =
        object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(1_792_677_789_000L)
        }

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(root, mustExist = false)
    }

    private fun chapters(count: Int): List<ExportChapter> {
        fileSystem.createDirectories(root)
        return List(count) { i ->
            val file = root / "c$i.txt"
            val text =
                (0 until 12).joinToString("\n\n") { p ->
                    "Paragraph $p of chapter $i. " +
                        "The road went on and on, and so did they. ".repeat(6 + p % 5)
                }
            fileSystem.write(file) { writeUtf8(text) }
            ExportChapter("Chapter ${i + 1}: Part ${i + 1}", textPath = file.toString())
        }
    }

    private fun job(
        chapters: List<ExportChapter>,
        meta: ExportMetadata =
            ExportMetadata("My Novel", "urn:test", "en", summary = "A story.", author = "Ann", genres = listOf("Drama", "Fantasy")),
    ) = ExportJob(
        (root / "out").toString(),
        meta,
        chapters,
        comicFormat = null,
        includeComicInfo = false,
        novelFormat = NovelExportFormat.Pdf,
    )

    private fun write(
        job: ExportJob,
        platform: BookPlatform,
        report: ExportReport = ExportReport(),
        tick: ExportTick = { _, _ -> },
    ): List<Path> = runBlocking { ExportWriter(fileSystem, NoEpubImageTranscoder, clock, platform).write(job, report, tick) }

    @Test
    fun `a novel becomes a pdf with bookmarks for its chapters, page numbers as a book has them, and links from the contents`() {
        val platform = StandInPlatform(fileSystem)
        val report = ExportReport()
        val files = write(job(chapters(5)), platform, report)

        assertEquals(listOf("My Novel.pdf"), files.map { it.name })
        assertTrue(report.notes.isEmpty(), report.notes.toString())
        val source = FilePdfSource(fileSystem.openReadOnly(files.single()))
        val index = assertNotNull(PdfPatcher.readIndex(source))
        val catalog = assertNotNull(PdfPatcher.readDict(source, index, assertNotNull(index.trailer.ref("Root")).number))
        val pages = ArrayList<Int>()
        PdfPatcher.collectPages(source, index, assertNotNull(catalog.ref("Pages")).number, pages, HashSet(), 0)

        // Title page, about page, contents, then five chapters (each longer than a page).
        val sink = assertNotNull(platform.sink)
        assertEquals(sink.pages.size, pages.size)
        // Bookmarks: Contents and each chapter.
        val outlines = assertNotNull(PdfPatcher.readDict(source, index, (catalog["Outlines"] as PdfRef).number))
        assertEquals("6", (outlines["Count"] as PdfNumber).raw)
        // Page numbers: roman for the front, then 1.
        val labels = ((catalog["PageLabels"] as PdfDict)["Nums"] as PdfArray).items
        assertEquals(4, labels.size)
        assertEquals("r", (labels[1] as PdfDict).name("S"))
        assertEquals("D", (labels[3] as PdfDict).name("S"))
        // Direction and language.
        assertEquals("L2R", (catalog["ViewerPreferences"] as PdfDict).name("Direction"))
        assertEquals("(en)", (catalog["Lang"] as PdfString).raw)
        // The contents page has a link for each chapter.
        val contentsPage = pages[2]
        val annots = (assertNotNull(PdfPatcher.readDict(source, index, contentsPage))["Annots"] as PdfArray).items
        assertEquals(5, annots.size)
        // The details are the book's.
        val info = assertNotNull(PdfPatcher.readDict(source, index, assertNotNull(index.trailer.ref("Info")).number))
        assertEquals("(My Novel)", (info["Title"] as PdfString).raw)
        assertEquals("(Ann)", (info["Author"] as PdfString).raw)
        assertEquals("(Drama, Fantasy)", (info["Keywords"] as PdfString).raw)
    }

    @Test
    fun `a right to left novel asks the viewer to turn pages from the left`() {
        val meta = ExportMetadata("كتاب", "urn:test", "ar", rightToLeft = true)
        val files = write(job(chapters(2), meta), StandInPlatform(fileSystem))
        val source = FilePdfSource(fileSystem.openReadOnly(files.single()))
        val index = assertNotNull(PdfPatcher.readIndex(source))
        val catalog = assertNotNull(PdfPatcher.readDict(source, index, assertNotNull(index.trailer.ref("Root")).number))
        assertEquals("R2L", (catalog["ViewerPreferences"] as PdfDict).name("Direction"))
        assertEquals("(ar)", (catalog["Lang"] as PdfString).raw)
    }

    @Test
    fun `the bar first shows the pages being set and then the pages being written`() {
        val stages = ArrayList<ExportStage>()
        val fractions = ArrayList<Double>()
        val report = ExportReport()
        write(job(chapters(4)), StandInPlatform(fileSystem), report) { _, fraction ->
            stages += report.stage
            fractions += fraction
        }
        assertEquals(ExportStage.Preparing, stages.first())
        assertEquals(ExportStage.Writing, stages.last())
        assertTrue(fractions.zipWithNext().all { (a, b) -> b >= a }, "the bar never goes back: $fractions")
        assertTrue(fractions.last() > 0.99)
    }

    @Test
    fun `a cancelled export leaves no file and no scratch`() {
        val platform = StandInPlatform(fileSystem)
        var seen = 0
        assertFailsWith<CancellationException> {
            write(job(chapters(4)), platform) { _, fraction ->
                if (fraction > 0.5 && ++seen == 1) throw CancellationException("stop")
            }
        }
        assertTrue(platform.sink?.cancelledOnce == true)
        assertFalse(fileSystem.exists(root / "out" / "My Novel.pdf"))
        assertFalse(fileSystem.exists(root / "out" / ".scratch"))
    }

    @Test
    fun `a build with no book platform says so instead of writing nothing`() {
        val error = assertFailsWith<ExportException> { write(job(chapters(1)), NoBookPlatform) }
        assertTrue("PDF" in error.message.orEmpty())
        assertTrue(fileSystem.list(root / "out").isEmpty())
    }
}
