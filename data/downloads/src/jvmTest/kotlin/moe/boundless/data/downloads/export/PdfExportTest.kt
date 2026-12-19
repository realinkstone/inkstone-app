package moe.boundless.data.downloads.export

import kotlinx.coroutines.runBlocking
import moe.boundless.core.model.downloads.ComicExportFormat
import moe.boundless.core.model.downloads.NovelExportFormat
import moe.boundless.core.model.export.ExportChapter
import moe.boundless.core.model.export.ExportException
import moe.boundless.core.model.export.ExportJob
import moe.boundless.core.model.export.ExportMetadata
import moe.boundless.core.model.export.ImageKind
import okio.FileSystem
import okio.Path
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

/** The PDF, zip and novel document exports, with pictures made by ImageIO so the PDF holds real JPEG and PNG data. */
class PdfExportTest {
    init {
        System.setProperty("java.awt.headless", "true")
    }

    private val fileSystem = FileSystem.SYSTEM
    private val root: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-pdf-${Random.nextLong().toULong().toString(16)}"
    private val clock =
        object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(1_792_677_789_000L)
        }

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(root, mustExist = false)
    }

    private fun picture(
        type: Int,
        width: Int,
        height: Int,
        format: String,
    ): ByteArray {
        val image = BufferedImage(width, height, type)
        for (y in 0 until height) {
            for (x in 0 until width) {
                image.setRGB(x, y, (0xFF shl 24) or (((x * 7) and 0xFF) shl 16) or (((y * 5) and 0xFF) shl 8) or 0x80)
            }
        }
        return ByteArrayOutputStream().also { check(ImageIO.write(image, format, it)) }.toByteArray()
    }

    private fun jpeg(
        width: Int = 40,
        height: Int = 60,
    ) = picture(BufferedImage.TYPE_INT_RGB, width, height, "jpg")

    private fun rgbPng(
        width: Int = 30,
        height: Int = 20,
    ) = picture(BufferedImage.TYPE_INT_RGB, width, height, "png")

    private fun alphaPng() = picture(BufferedImage.TYPE_INT_ARGB, 12, 12, "png")

    private fun palettePng() = picture(BufferedImage.TYPE_BYTE_INDEXED, 16, 16, "png")

    // Just the headers of a JPEG with the given frame, enough for the PDF to read its size and kind.
    private fun jpegHeader(
        marker: Int = 0xC0,
        width: Int = 10,
        height: Int = 20,
        components: Int = 3,
        precision: Int = 8,
    ): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), marker.toByte(), 0, 17, precision.toByte()) +
            byteArrayOf((height shr 8).toByte(), height.toByte(), (width shr 8).toByte(), width.toByte(), components.toByte()) +
            ByteArray(9)

    private fun page(
        name: String,
        bytes: ByteArray,
    ): String {
        val path = root / "pages" / name
        fileSystem.createDirectories(path.parent!!)
        fileSystem.write(path) { write(bytes) }
        return path.toString()
    }

    private val meta = ExportMetadata("My Title", "urn:test", "en", summary = "About it", author = "Ann", rightToLeft = false)

    private fun job(
        format: ComicExportFormat?,
        chapters: List<ExportChapter>,
        metadata: ExportMetadata = meta,
        novelFormat: NovelExportFormat = NovelExportFormat.Epub,
        cover: String? = null,
    ) = ExportJob(
        (root / "out").toString(),
        metadata,
        chapters,
        format,
        includeComicInfo = true,
        coverPath = cover,
        novelFormat = novelFormat,
    )

    private fun write(
        job: ExportJob,
        transcoder: EpubImageTranscoder = NoEpubImageTranscoder,
    ): List<Path> = runBlocking { ExportWriter(fileSystem, transcoder, clock).write(job) { _, _ -> } }

    private fun pdfOf(path: Path): ByteArray = fileSystem.read(path) { readByteArray() }

    private fun ByteArray.text(): String = String(this, Charsets.ISO_8859_1)

    private fun indexOf(
        haystack: ByteArray,
        needle: ByteArray,
    ): Int {
        outer@ for (i in 0..haystack.size - needle.size) {
            for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }

    // Every cross reference entry must point at the start of its own object, and the trailer at the table.
    private fun assertCrossReferenceIsSound(pdf: ByteArray) {
        val text = pdf.text()
        val start = Regex("startxref\\n(\\d+)\\n%%EOF\\n$").find(text)!!.groupValues[1].toInt()
        assertTrue(text.startsWith("xref\n", start))
        val lines = text.substring(start).lines()
        val count = lines[1].substringAfter(' ').toInt()
        for (number in 1 until count) {
            val entry = lines[2 + number]
            assertEquals(20, entry.length + 1, "an entry is 20 bytes")
            val offset = entry.substring(0, 10).toInt()
            assertTrue(text.startsWith("$number 0 obj\n", offset), "object $number is at $offset")
        }
    }

    @Test
    fun `a jpeg and a plain png go into the pdf as they are`() {
        val jpg = jpeg()
        val png = rgbPng()
        val chapters = listOf(ExportChapter("Ch 1", listOf(page("a.jpg", jpg), page("b.png", png))))

        val files = write(job(ComicExportFormat.Pdf, chapters))

        assertEquals(listOf("My Title.pdf"), files.map { it.name })
        val pdf = pdfOf(files.single())
        val text = pdf.text()
        assertTrue(text.startsWith("%PDF-1.5\n") && text.endsWith("%%EOF\n"))
        assertTrue("/Count 2 " in text)
        assertTrue("/Filter /DCTDecode /Length ${jpg.size}" in text)
        assertTrue("/Width 30 /Height 20 /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /FlateDecode" in text)
        assertTrue("/DecodeParms << /Predictor 15 /Colors 3 /BitsPerComponent 8 /Columns 30 >>" in text)
        assertTrue(indexOf(pdf, jpg) > 0, "the jpeg is in the file untouched")
        assertTrue("/MediaBox [0 0 40 60]" in text && "/MediaBox [0 0 30 20]" in text)
        assertCrossReferenceIsSound(pdf)
    }

    @Test
    fun `a palette png keeps its palette`() {
        val chapters = listOf(ExportChapter("Ch 1", listOf(page("a.png", palettePng()))))
        val text = pdfOf(write(job(ComicExportFormat.Pdf, chapters)).single()).text()
        assertTrue("/ColorSpace [/Indexed /DeviceRGB " in text)
        assertTrue("/Colors 1 /BitsPerComponent 8" in text)
    }

    @Test
    fun `chapters are bookmarks and a single chapter has none`() {
        val two = listOf(ExportChapter("Ch 1", listOf(page("a.jpg", jpeg()))), ExportChapter("Ch 2", listOf(page("b.jpg", jpeg()))))
        val text = pdfOf(write(job(ComicExportFormat.Pdf, two)).single()).text()
        assertTrue("/Type /Outlines" in text && "/Title (Ch 1)" in text && "/Title (Ch 2)" in text)
        assertTrue("/PageMode /UseOutlines" in text && "/Count 2" in text)
        assertEquals(2, Regex("/Dest \\[\\d+ 0 R /Fit\\]").findAll(text).count())

        fileSystem.deleteRecursively(root / "out")
        val one = listOf(ExportChapter("Only", listOf(page("c.jpg", jpeg()))))
        assertFalse("/Outlines" in pdfOf(write(job(ComicExportFormat.Pdf, one)).single()).text())
    }

    @Test
    fun `the direction a pdf is read in is written either way`() {
        val chapters = listOf(ExportChapter("Ch 1", listOf(page("a.jpg", jpeg()))))
        assertTrue("/Direction /R2L" in pdfOf(write(job(ComicExportFormat.Pdf, chapters, meta.copy(rightToLeft = true))).single()).text())
        fileSystem.deleteRecursively(root / "out")
        assertTrue("/Direction /L2R" in pdfOf(write(job(ComicExportFormat.Pdf, chapters)).single()).text())
    }

    @Test
    fun `the details are plain text or hex when they are not ascii`() {
        val chapters = listOf(ExportChapter("Ch 1", listOf(page("a.jpg", jpeg()))))
        val plain = pdfOf(write(job(ComicExportFormat.Pdf, chapters, meta.copy(title = "A (b) \\ c"))).single()).text()
        val info = plain.substringAfter("/Title")
        assertTrue("/Title (A \\(b\\) \\\\ c)" in plain, info.take(120))
        assertTrue("/Author (Ann)" in plain && "/Subject (About it)" in plain, info.take(200))
        assertTrue(Regex("/CreationDate \\(D:\\d{14}Z\\)").containsMatchIn(plain), info.take(200))

        fileSystem.deleteRecursively(root / "out")
        val kana = pdfOf(write(job(ComicExportFormat.Pdf, chapters, meta.copy(title = "進撃"))).single()).text()
        assertTrue("/Title <FEFF90326483>" in kana, kana.substringAfter("/Title").take(80))
    }

    @Test
    fun `a very tall page is scaled to fit what viewers accept`() {
        val strip = page("strip.jpg", jpegHeader(width = 800, height = 28_000))
        val text = pdfOf(write(job(ComicExportFormat.Pdf, listOf(ExportChapter("Ch 1", listOf(strip))))).single()).text()
        assertTrue("/MediaBox [0 0 400 14000]" in text)
        assertTrue("/Width 800 /Height 28000" in text, "the picture itself is not resampled")
    }

    @Test
    fun `a page the pdf cannot take whole is re-encoded as an opaque jpeg`() {
        val chapters = listOf(ExportChapter("Ch 1", listOf(page("a.png", alphaPng()), page("b.jpg", jpeg()))))
        var asked = 0
        val transcoder =
            object : EpubImageTranscoder {
                override fun transcode(
                    source: Path,
                    target: Path,
                    opaque: Boolean,
                    lossless: Boolean,
                ): TranscodedImage? {
                    assertTrue(opaque, "a pdf has no use for transparency")
                    asked++
                    fileSystem.write(target) { write(jpeg(12, 12)) }
                    return TranscodedImage(ImageKind.Jpeg, 12, 12)
                }
            }

        val text = pdfOf(write(job(ComicExportFormat.Pdf, chapters), transcoder).single()).text()

        assertEquals(1, asked)
        assertTrue("/Count 2 " in text && "/Width 12 /Height 12" in text)
        assertFalse(fileSystem.exists(root / "out" / ".scratch"))
    }

    @Test
    fun `a pdf of pages none of which can be read fails and leaves no file`() {
        val chapters = listOf(ExportChapter("Ch 1", listOf(page("a.png", alphaPng()), page("b.bin", ByteArray(8)))))
        assertFailsWith<ExportException> { write(job(ComicExportFormat.Pdf, chapters)) }
        assertTrue(fileSystem.list(root / "out").isEmpty())
    }

    @Test
    fun `jpeg frames the pdf cannot take are left for the re-encoder`() {
        assertNotNull(PdfImages.jpeg(jpegHeader()))
        assertNotNull(PdfImages.jpeg(jpegHeader(marker = 0xC2)), "progressive")
        assertNotNull(PdfImages.jpeg(jpegHeader(components = 1)))
        assertNull(PdfImages.jpeg(jpegHeader(components = 4)), "cmyk")
        assertNull(PdfImages.jpeg(jpegHeader(marker = 0xC9)), "arithmetic coding")
        assertNull(PdfImages.jpeg(jpegHeader(precision = 12)))
        assertNull(PdfImages.jpeg(byteArrayOf(0xFF.toByte(), 0xD8.toByte())))
    }

    @Test
    fun `png forms the pdf cannot take whole are left for the re-encoder`() {
        assertNotNull(PdfImages.png(rgbPng()))
        assertNull(PdfImages.png(alphaPng()), "an alpha channel")
        assertNull(PdfImages.png(rgbPng().copyOf(40)), "a truncated file")
        assertNull(PdfImages.png(ByteArray(64)))
        val interlaced = rgbPng().also { it[28] = 1 }
        assertNull(PdfImages.png(interlaced), "interlacing")
    }

    @Test
    fun `a zip of pictures is the cbz layout without comic info`() {
        val chapters =
            listOf(
                ExportChapter("Ch 1", listOf(page("a.jpg", jpeg()), page("b.png", rgbPng()))),
                ExportChapter("Ch 2", listOf(page("c.jpg", jpeg()))),
            )

        val files = write(job(ComicExportFormat.ImageZip, chapters))

        assertEquals(listOf("My Title.zip"), files.map { it.name })
        val names = ZipFile(files.single().toFile()).use { zip -> zip.entries().toList().map { it.name } }
        assertEquals(listOf("001 Ch 1/001.jpg", "001 Ch 1/002.png", "002 Ch 2/001.jpg"), names)
    }

    private fun novel(vararg texts: String): List<ExportChapter> =
        texts.mapIndexed { i, text ->
            val path = root / "text" / "$i.txt"
            fileSystem.createDirectories(path.parent!!)
            fileSystem.write(path) { writeUtf8(text) }
            ExportChapter("Ch ${i + 1}", textPath = path.toString())
        }

    @Test
    fun `a novel as html is one page with a contents list and the cover inline`() {
        val cover = page("cover.png", rgbPng())
        val chapters = novel("First line.\nStill first.\n\nSecond <paragraph>.", "Only one.")

        val files = write(job(null, chapters, novelFormat = NovelExportFormat.Html, cover = cover))

        assertEquals(listOf("My Title.html"), files.map { it.name })
        val html = fileSystem.read(files.single()) { readUtf8() }
        assertTrue(html.startsWith("<!DOCTYPE html>") && html.endsWith("</html>\n"))
        assertTrue("<title>My Title</title>" in html && "<p class=\"by\">Ann</p>" in html)
        assertTrue("<img class=\"cover\" src=\"data:image/png;base64," in html)
        assertTrue("<span class=\"t\">Ch 2</span>" in html && "<section class=\"chapter\" id=\"c2\">" in html)
        assertTrue("<p class=\"first\">First line. Still first.</p>" in html && "<p>Second &lt;paragraph&gt;.</p>" in html)
        assertTrue("<nav class=\"toc\" id=\"toc\">" in html && "<a href=\"#toc\">Contents</a>" in html)
    }

    @Test
    fun `a novel as text reads title then chapters`() {
        val files = write(job(null, novel("One.\n\nTwo.", "Three."), novelFormat = NovelExportFormat.Text))

        assertEquals(listOf("My Title.txt"), files.map { it.name })
        assertEquals(
            "My Title\n========\n\nby Ann\n\nAbout it\n\nContents\n--------\n1. Ch 1\n2. Ch 2\n" +
                "\n\n\nCh 1\n----\n\nOne.\n\nTwo.\n\n\n\nCh 2\n----\n\nThree.\n",
            fileSystem.read(files.single()) { readUtf8() },
        )
    }

    @Test
    fun `a failed novel document leaves no partial file`() {
        val missing = listOf(ExportChapter("Ch 1", textPath = (root / "gone.txt").toString()))
        assertFailsWith<Exception> { write(job(null, missing, novelFormat = NovelExportFormat.Html)) }
        assertTrue(fileSystem.list(root / "out").isEmpty())
    }

    // A palette picture with a tRNS chunk added before its data: see-through pixels without an alpha channel.
    private fun withTransparencyChunk(png: ByteArray): ByteArray {
        val idat =
            (8 until png.size - 4).first {
                png[it] == 'I'.code.toByte() && png[it + 1] == 'D'.code.toByte() &&
                    png[it + 2] == 'A'.code.toByte() &&
                    png[it + 3] == 'T'.code.toByte()
            } -
                4
        val type = "tRNS".encodeToByteArray()
        val data = byteArrayOf(0)
        val crc =
            java.util.zip
                .CRC32()
                .apply {
                    update(type)
                    update(data)
                }.value

        fun int(value: Long) = byteArrayOf((value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())
        return png.copyOfRange(0, idat) + int(data.size.toLong()) + type + data + int(crc) + png.copyOfRange(idat, png.size)
    }

    @Test
    fun `a png whose palette has see through entries is flattened, not embedded with them solid`() {
        assertNotNull(PdfImages.png(palettePng()), "the plain palette picture is taken whole")
        assertNull(PdfImages.png(withTransparencyChunk(palettePng())))
    }
}
