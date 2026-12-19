package moe.boundless.data.downloads.export

import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import moe.boundless.core.model.downloads.ComicExportFormat
import moe.boundless.core.model.export.ExportChapter
import moe.boundless.core.model.export.ExportException
import moe.boundless.core.model.export.ExportJob
import moe.boundless.core.model.export.ExportMarkup
import moe.boundless.core.model.export.ExportMetadata
import moe.boundless.core.model.export.ImageKind
import okio.FileSystem
import okio.Path
import okio.buffer
import java.util.zip.ZipFile
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class ExportWriterTest {
    private val fileSystem = FileSystem.SYSTEM
    private val root: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-export-${Random.nextLong().toULong().toString(16)}"
    private val clock =
        object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(1_792_677_789_000L)
        }

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(root, mustExist = false)
    }

    private fun png(
        width: Int,
        height: Int,
        marker: Int,
    ): ByteArray {
        val out = ByteArray(40) { marker.toByte() }
        val head =
            byteArrayOf(
                0x89.toByte(),
                'P'.code.toByte(),
                'N'.code.toByte(),
                'G'.code.toByte(),
                0x0D,
                0x0A,
                0x1A,
                0x0A,
                0,
                0,
                0,
                13,
                'I'.code.toByte(),
                'H'.code.toByte(),
                'D'.code.toByte(),
                'R'.code.toByte(),
            )
        head.copyInto(out)
        for (i in 0 until 4) {
            out[16 + i] = (width shr (24 - 8 * i)).toByte()
            out[20 + i] = (height shr (24 - 8 * i)).toByte()
        }
        return out
    }

    private fun jpeg(
        width: Int,
        height: Int,
    ): ByteArray =
        byteArrayOf(
            0xFF.toByte(),
            0xD8.toByte(),
            0xFF.toByte(),
            0xE0.toByte(),
            0,
            4,
            0,
            0,
            0xFF.toByte(),
            0xC0.toByte(),
            0,
            17,
            8,
            (height shr 8).toByte(),
            height.toByte(),
            (width shr 8).toByte(),
            width.toByte(),
            3,
            1,
            0x22,
            0,
            2,
            0x11,
            1,
            3,
            0x11,
            1,
        )

    private fun webp(): ByteArray =
        ByteArray(32).also { b ->
            "RIFF".forEachIndexed { i, c -> b[i] = c.code.toByte() }
            "WEBP".forEachIndexed { i, c -> b[8 + i] = c.code.toByte() }
        }

    private fun page(
        name: String,
        bytes: ByteArray,
    ): String {
        val path = root / "pages" / name
        fileSystem.createDirectories(path.parent!!)
        fileSystem.write(path) { write(bytes) }
        return path.toString()
    }

    private fun job(
        format: ComicExportFormat?,
        chapters: List<ExportChapter>,
        cover: String? = null,
        meta: ExportMetadata =
            ExportMetadata("My Title", "urn:test", "en", summary = "A & B", author = "Ann", genres = listOf("Action"), rightToLeft = true),
    ) = ExportJob((root / "out").toString(), meta, chapters, format, includeComicInfo = true, coverPath = cover)

    private fun write(
        job: ExportJob,
        transcoder: EpubImageTranscoder = NoEpubImageTranscoder,
    ): List<Path> = runBlocking { ExportWriter(fileSystem, transcoder, clock).write(job) { _, _ -> } }

    private fun entries(path: Path): List<String> = ZipFile(path.toFile()).use { zip -> zip.entries().toList().map { it.name } }

    private fun text(
        path: Path,
        name: String,
    ): String = ZipFile(path.toFile()).use { zip -> zip.getInputStream(zip.getEntry(name)).readBytes().decodeToString() }

    @Test
    fun `a single cbz holds every picture flat in reading order with its comic info`() {
        val a = jpeg(10, 20)
        val b = png(30, 40, 1)
        val chapters = listOf(ExportChapter("Ch 1", listOf(page("1a", a), page("1b", b))), ExportChapter("Ch 2", listOf(page("2a", a))))

        val files = write(job(ComicExportFormat.CbzSingle, chapters))

        assertEquals(listOf("My Title.cbz"), files.map { it.name })
        assertEquals(listOf("ComicInfo.xml", "c0001_p001.jpg", "c0001_p002.png", "c0002_p001.jpg"), entries(files.single()))
        val info = text(files.single(), "ComicInfo.xml")
        assertTrue("<Series>My Title</Series>" in info && "<PageCount>3</PageCount>" in info && "<Manga>YesAndRightToLeft</Manga>" in info)
        assertTrue("<Summary>A &amp; B</Summary>" in info)
        assertTrue("<Page Image=\"0\" Type=\"FrontCover\" Bookmark=\"Ch 1\" />" in info && "<Page Image=\"2\" Bookmark=\"Ch 2\" />" in info)
        ZipFile(files.single().toFile()).use { zip ->
            assertContentEquals(b, zip.getInputStream(zip.getEntry("c0001_p002.png")).readBytes())
        }
    }

    @Test
    fun `one cbz per chapter names each file by its chapter`() {
        val chapters = listOf(ExportChapter("Ch 1", listOf(page("1a", jpeg(1, 1)))), ExportChapter("Ch 2", listOf(page("2a", jpeg(1, 1)))))

        val files = write(job(ComicExportFormat.CbzPerChapter, chapters))

        assertEquals(listOf("My Title - 0001.cbz", "My Title - 0002.cbz"), files.map { it.name })
        assertEquals(listOf("ComicInfo.xml", "001.jpg"), entries(files[1]))
        assertTrue("<Number>2</Number>" in text(files[1], "ComicInfo.xml"))
    }

    @Test
    fun `a comic epub keeps the mimetype first and transcodes what e-readers refuse`() {
        val chapters = listOf(ExportChapter("Ch 1", listOf(page("1a", jpeg(100, 200)), page("1b", webp()), page("1c", ByteArray(8)))))
        val transcoder =
            object : EpubImageTranscoder {
                override fun transcode(
                    source: Path,
                    target: Path,
                    opaque: Boolean,
                    lossless: Boolean,
                ): TranscodedImage? {
                    if (fileSystem.read(source) { readByteArray() }.size != 32) return null
                    fileSystem.write(target) { write(png(7, 9, 5)) }
                    return TranscodedImage(ImageKind.Png, 7, 9)
                }
            }

        val files = write(job(ComicExportFormat.Epub, chapters), transcoder)

        val names = entries(files.single())
        assertEquals("mimetype", names.first())
        assertEquals("application/epub+zip", text(files.single(), "mimetype"))
        assertTrue("OEBPS/images/c0001p0001.jpg" in names && "OEBPS/images/c0001p0002.png" in names)
        assertFalse(names.any { "p0003" in it }, "the unreadable page is skipped")
        val opf = text(files.single(), "OEBPS/content.opf")
        assertTrue("pre-paginated" in opf && "page-progression-direction=\"rtl\"" in opf)
        assertTrue("properties=\"cover-image\"" in opf, "the first page stands in for a cover")
        assertTrue("width=7, height=9" in text(files.single(), "OEBPS/pages/c0001p0002.xhtml"))
        assertFalse(fileSystem.exists(root / "out" / ".scratch"))
        // The front of the book: a title page, then a page of its own before the chapter; one chapter needs no contents page.
        assertTrue("OEBPS/pages/title.xhtml" in names && "OEBPS/pages/chapter0001.xhtml" in names)
        assertFalse("OEBPS/pages/contents.xhtml" in names)
        val spine = Regex("idref=\"([^\"]+)\"").findAll(opf.substringAfter("<spine")).map { it.groupValues[1] }.toList()
        assertEquals(listOf("page-title", "chapter-0001"), spine.take(2))
        assertTrue("epub:type=\"bodymatter\"" in text(files.single(), "OEBPS/nav.xhtml"))
    }

    @Test
    fun `an epub of pages none of which can be read fails and leaves no file`() {
        val chapters = listOf(ExportChapter("Ch 1", listOf(page("1a", ByteArray(8)))))

        assertFailsWith<ExportException> { write(job(ComicExportFormat.Epub, chapters)) }

        assertTrue(fileSystem.list(root / "out").isEmpty())
    }

    @Test
    fun `a novel epub has one reflowable page per chapter`() {
        val one = root / "one.txt"
        val two = root / "two.txt"
        fileSystem.createDirectories(root)
        fileSystem.write(one) { writeUtf8("First line.\nStill first.\n\nSecond <paragraph>.") }
        fileSystem.write(two) { writeUtf8("Only one.") }
        val chapters = listOf(ExportChapter("Ch 1", textPath = one.toString()), ExportChapter("Ch 2", textPath = two.toString()))

        val files = write(job(null, chapters))

        val xhtml = text(files.single(), "OEBPS/text/ch0001.xhtml")
        assertTrue("<p class=\"first\">First line. Still first.</p>" in xhtml && "<p>Second &lt;paragraph&gt;.</p>" in xhtml)
        val opf = text(files.single(), "OEBPS/content.opf")
        assertFalse("pre-paginated" in opf)
        assertTrue("href=\"style.css\"" in opf && "idref=\"ch0002\"" in opf)
    }

    @Test
    fun `a novel epub opens like a book with a title page, a contents page, landmarks and chapter openings`() {
        val one = root / "one.txt"
        val two = root / "two.txt"
        fileSystem.createDirectories(root)
        fileSystem.write(one) { writeUtf8("Opening.\n\n***\n\nAfter the break.") }
        fileSystem.write(two) { writeUtf8("Only one.") }
        val chapters =
            listOf(
                ExportChapter("Chapter 1: The Gate", textPath = one.toString()),
                ExportChapter("Chapter 2", textPath = two.toString()),
            )

        val files = write(job(null, chapters))

        val opf = text(files.single(), "OEBPS/content.opf")
        val spine = Regex("idref=\"([^\"]+)\"").findAll(opf.substringAfter("<spine")).map { it.groupValues[1] }.toList()
        assertEquals(listOf("title-page", "contents-page", "ch0001", "ch0002"), spine)
        val title = text(files.single(), "OEBPS/text/title.xhtml")
        assertTrue("Exported from Boundless" in title && "epub:type=\"titlepage\"" in title)
        val contents = text(files.single(), "OEBPS/text/contents.xhtml")
        assertTrue("href=\"ch0001.xhtml\"" in contents && "The Gate" in contents)
        val nav = text(files.single(), "OEBPS/nav.xhtml")
        assertTrue("epub:type=\"landmarks\"" in nav && "epub:type=\"bodymatter\"" in nav && "epub:type=\"toc\"" in nav)
        val chapter = text(files.single(), "OEBPS/text/ch0001.xhtml")
        assertTrue("<p class=\"eyebrow\">Chapter 1</p>" in chapter && "<h1 class=\"title\">The Gate</h1>" in chapter)
        assertTrue("<p class=\"break\">" in chapter && "***" !in chapter.substringAfter("</header>"))
        assertTrue("<h1 class=\"title\">Chapter 2</h1>" in text(files.single(), "OEBPS/text/ch0002.xhtml"))
    }

    @Test
    fun `a chapter label splits into its number and its name`() {
        assertEquals("Chapter 12" to "The Gate", ExportMarkup.splitChapterLabel("Chapter 12: The Gate"))
        assertEquals("Ch.3" to "Title", ExportMarkup.splitChapterLabel("Ch.3 - Title"))
        assertEquals(null to "Chapter 12", ExportMarkup.splitChapterLabel("Chapter 12"))
        assertEquals(null to "Prologue", ExportMarkup.splitChapterLabel("Prologue"))
        assertTrue(ExportMarkup.isSceneBreak("* * *") && ExportMarkup.isSceneBreak("---") && !ExportMarkup.isSceneBreak("Hello"))
    }

    @Test
    fun `an empty job is refused`() {
        assertFailsWith<ExportException> { write(job(ComicExportFormat.CbzSingle, emptyList())) }
    }

    @Test
    fun `an archive of more than 65535 entries is written in zip64 form`() {
        fileSystem.createDirectories(root)
        val target = root / "big.zip"
        val zipSink = fileSystem.sink(target).buffer()
        val zip = ZipWriter(zipSink, 1_792_677_789_000L)
        for (i in 0 until 70_000) zip.addBytes("e/$i", byteArrayOf((i and 0xFF).toByte()))
        zip.finish()
        zipSink.close()

        ZipFile(target.toFile()).use { z ->
            assertEquals(70_000, z.size())
            assertEquals(((69_999) and 0xFF).toByte(), z.getInputStream(z.getEntry("e/69999")).readBytes().single())
        }
    }

    @Test
    fun `crc32 matches the reference value`() {
        // The standard check value for "123456789".
        assertEquals(0xCBF43926.toInt(), Crc32.update(0, "123456789".encodeToByteArray()))
    }

    @Test
    fun `image probe reads sizes from the headers`() {
        val probe = ImageProbe(fileSystem)
        val j = root / "a.jpg"
        val p = root / "a.png"
        fileSystem.createDirectories(root)
        fileSystem.write(j) { write(jpeg(321, 654)) }
        fileSystem.write(p) { write(png(111, 222, 0)) }

        assertEquals(ImageSize(321, 654), probe.sizeOf(j, probe.kindOf(j)))
        assertEquals(ImageSize(111, 222), probe.sizeOf(p, probe.kindOf(p)))
        assertEquals(ImageKind.Unknown, probe.kindOf(root / "missing"))
    }

    @Test
    fun `a left to right cbz says so and a right to left one says the other`() {
        val chapters = listOf(ExportChapter("Ch 1", listOf(page("1a", jpeg(10, 20)))))
        val ltr = write(job(ComicExportFormat.CbzSingle, chapters, meta = ExportMetadata("T", "urn:t", "en")))
        assertTrue("<Manga>No</Manga>" in text(ltr.single(), "ComicInfo.xml"))
        fileSystem.deleteRecursively(root / "out")
        val rtl = write(job(ComicExportFormat.CbzSingle, chapters, meta = ExportMetadata("T", "urn:t", "ja", rightToLeft = true)))
        assertTrue("<Manga>YesAndRightToLeft</Manga>" in text(rtl.single(), "ComicInfo.xml"))
    }

    @Test
    fun `a right to left novel epub turns its pages from the left and sets its text from the right`() {
        val one = root / "one.txt"
        fileSystem.createDirectories(root)
        fileSystem.write(one) { writeUtf8("نص") }
        val chapters = listOf(ExportChapter("الفصل 1", textPath = one.toString()))

        val files = write(job(null, chapters, meta = ExportMetadata("كتاب", "urn:t", "ar", rightToLeft = true)))

        assertTrue("page-progression-direction=\"rtl\"" in text(files.single(), "OEBPS/content.opf"))
        assertTrue(" dir=\"rtl\"" in text(files.single(), "OEBPS/text/ch0001.xhtml"))
        assertTrue(" dir=\"rtl\"" in text(files.single(), "OEBPS/text/title.xhtml"))
    }

    @Test
    fun `a page that cannot be read is counted so the reader is told`() {
        val chapters = listOf(ExportChapter("Ch 1", listOf(page("1a", jpeg(10, 20)), page("1b", ByteArray(8)))))
        val report = ExportReport()

        runBlocking {
            ExportWriter(
                fileSystem,
                NoEpubImageTranscoder,
                clock,
            ).write(job(ComicExportFormat.Epub, chapters), report) { _, _ -> }
        }

        assertEquals(1, report.skippedPages)
    }

    @Test
    fun `a comic epub contents lists only the chapters that got a page`() {
        val chapters =
            listOf(
                ExportChapter("Ch 1", listOf(page("1a", jpeg(10, 20)))),
                ExportChapter("Ch 2 empty", emptyList()),
                ExportChapter("Ch 3 broken", listOf(page("3a", ByteArray(8)))),
                ExportChapter("Ch 4", listOf(page("4a", jpeg(10, 20)))),
            )

        val file = write(job(ComicExportFormat.Epub, chapters)).single()

        val contents = text(file, "OEBPS/pages/contents.xhtml")
        assertTrue("Ch 1" in contents && "Ch 4" in contents)
        assertFalse("Ch 2" in contents || "Ch 3" in contents)
        assertTrue("chapter0004.xhtml" in contents && "chapter0002.xhtml" !in contents)
        val opf = text(file, "OEBPS/content.opf")
        val spine = Regex("idref=\"([^\"]+)\"").findAll(opf.substringAfter("<spine")).map { it.groupValues[1] }.toList()
        assertTrue(spine.indexOf("page-contents") in 0 until spine.indexOf("chapter-0001"))
    }

    @Test
    fun `a cbz skips a missing page and a page that is not a picture and counts them`() {
        val gone = (root / "pages" / "gone.png").toString()
        val chapters =
            listOf(
                ExportChapter(
                    "Ch 1",
                    listOf(page("1a", jpeg(10, 20)), gone, page("1c", "<html>".encodeToByteArray()), page("1d", png(5, 5, 1))),
                ),
            )
        val report = ExportReport()

        val files =
            runBlocking {
                ExportWriter(
                    fileSystem,
                    NoEpubImageTranscoder,
                    clock,
                ).write(job(ComicExportFormat.CbzSingle, chapters), report) { _, _ -> }
            }

        assertEquals(listOf("ComicInfo.xml", "c0001_p001.jpg", "c0001_p002.png"), entries(files.single()))
        assertEquals(2, report.skippedPages)
        assertTrue("<PageCount>2</PageCount>" in text(files.single(), "ComicInfo.xml"))
    }

    @Test
    fun `a cbz keeps pictures in formats the probe does not know and skips empty and text pages`() {
        val jxl = byteArrayOf(0xFF.toByte(), 0x0A, 1, 2, 3, 4)
        val tiff = byteArrayOf('I'.code.toByte(), 'I'.code.toByte(), 42, 0, 8, 0, 0, 0)
        val chapters =
            listOf(
                ExportChapter(
                    "Ch 1",
                    listOf(
                        page("a", jxl),
                        page("b", tiff),
                        page("c", ByteArray(0)),
                        page("d", " \n{\"error\":1}".encodeToByteArray()),
                        page("e", byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte(), '<'.code.toByte(), 'x'.code.toByte())),
                    ),
                ),
            )
        val report = ExportReport()

        val files =
            runBlocking {
                ExportWriter(
                    fileSystem,
                    NoEpubImageTranscoder,
                    clock,
                ).write(job(ComicExportFormat.CbzSingle, chapters), report) { _, _ -> }
            }

        assertEquals(listOf("ComicInfo.xml", "c0001_p001.jxl", "c0001_p002.jpg"), entries(files.single()))
        assertEquals(3, report.skippedPages)
    }

    @Test
    fun `a cbz of pages none of which are pictures fails with a plain message and leaves no file`() {
        val chapters = listOf(ExportChapter("Ch 1", listOf((root / "pages" / "none.png").toString())))

        val failure = assertFailsWith<ExportException> { write(job(ComicExportFormat.CbzPerChapter, chapters)) }

        assertFalse(root.toString() in failure.message.orEmpty())
        assertTrue(fileSystem.list(root / "out").isEmpty())
    }

    @Test
    fun `two exports at once keep their own reports`() {
        val good = listOf(ExportChapter("Ch 1", listOf(page("g1", jpeg(10, 20)), page("g2", jpeg(10, 20)))))
        val bad =
            listOf(ExportChapter("Ch 1", listOf(page("b1", jpeg(10, 20)), page("b2", "<x>".encodeToByteArray()), page("b3", ByteArray(0)))))
        val writer = ExportWriter(fileSystem, NoEpubImageTranscoder, clock)
        val goodReport = ExportReport()
        val badReport = ExportReport()

        runBlocking {
            val a = async { writer.write(job(ComicExportFormat.CbzSingle, good), goodReport) { _, _ -> } }
            val b =
                async {
                    writer.write(
                        job(ComicExportFormat.CbzSingle, bad).copy(outputDir = (root / "out2").toString()),
                        badReport,
                    ) { _, _ -> }
                }
            a.await()
            b.await()
        }

        assertEquals(0, goodReport.skippedPages)
        assertEquals(2, badReport.skippedPages)
    }

    @Test
    fun `a webp is lossless only when its picture chunk is VP8L`() {
        fileSystem.createDirectories(root)

        fun riff(chunks: ByteArray): ByteArray = "RIFF".encodeToByteArray() + byteArrayOf(0, 0, 0, 0) + "WEBP".encodeToByteArray() + chunks

        fun chunk(
            type: String,
            size: Int,
        ): ByteArray = type.encodeToByteArray() + byteArrayOf(size.toByte(), 0, 0, 0) + ByteArray(size + (size and 1))

        val lossless = root / "lossless.webp"
        val lossy = root / "lossy.webp"
        val extendedLossy = root / "extended.webp"
        fileSystem.write(lossless) { write(riff(chunk("VP8L", 4))) }
        fileSystem.write(lossy) { write(riff(chunk("VP8 ", 4))) }
        fileSystem.write(extendedLossy) { write(riff(chunk("VP8X", 10) + chunk("ALPH", 3) + chunk("VP8 ", 4))) }
        val probe = ImageProbe(fileSystem)

        assertTrue(probe.isLossless(lossless, ImageKind.Webp))
        assertFalse(probe.isLossless(lossy, ImageKind.Webp))
        assertFalse(probe.isLossless(extendedLossy, ImageKind.Webp))
        assertTrue(probe.isLossless(root / "x.png", ImageKind.Png))
        assertFalse(probe.isLossless(root / "x.jpg", ImageKind.Jpeg))
    }
}
