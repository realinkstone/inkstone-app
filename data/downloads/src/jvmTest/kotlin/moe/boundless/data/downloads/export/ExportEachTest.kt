package moe.boundless.data.downloads.export

import kotlinx.coroutines.runBlocking
import moe.boundless.core.model.downloads.ComicExportFormat
import moe.boundless.core.model.downloads.NovelExportFormat
import moe.boundless.core.model.export.ExportChapter
import moe.boundless.core.model.export.ExportJob
import moe.boundless.core.model.export.ExportMetadata
import okio.FileSystem
import okio.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class ExportEachTest {
    private val fileSystem = FileSystem.SYSTEM
    private val root: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-each-${Random.nextLong().toULong().toString(16)}"
    private val clock =
        object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(1_792_677_789_000L)
        }
    private val meta = ExportMetadata("My Title", "urn:test", "en")
    private val numbers = listOf(2, 9, 10, 12, 17, 30)

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(root, mustExist = false)
    }

    private fun jpeg(
        width: Int,
        height: Int,
    ): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 4, 0, 0, 0xFF.toByte(), 0xC0.toByte(), 0, 17, 8) +
            byteArrayOf(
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

    private fun page(name: String): String {
        val path = root / "pages" / name
        fileSystem.createDirectories(path.parent!!)
        fileSystem.write(path) { write(jpeg(10, 20)) }
        return path.toString()
    }

    private fun text(name: String): String {
        val path = root / "text" / name
        fileSystem.createDirectories(path.parent!!)
        fileSystem.write(path) { writeUtf8("Words of $name.") }
        return path.toString()
    }

    private fun comics(labels: List<String> = numbers.map { "Chapter $it" }) =
        labels.mapIndexed { i, label -> ExportChapter(label, listOf(page("c$i-a"), page("c$i-b"))) }

    private fun novel(labels: List<String> = numbers.map { "Chapter $it" }) =
        labels.mapIndexed { i, label -> ExportChapter(label, textPath = text("n$i")) }

    private fun write(job: ExportJob): List<Path> =
        runBlocking { ExportWriter(fileSystem, NoEpubImageTranscoder, clock).write(job) { _, _ -> } }

    private fun job(
        format: ComicExportFormat?,
        chapters: List<ExportChapter>,
        perChapter: Boolean = false,
        novelFormat: NovelExportFormat = NovelExportFormat.Epub,
    ) = ExportJob((root / "out").toString(), meta, chapters, format, true, null, novelFormat, perChapter)

    private fun names(path: Path): List<String> = ZipFile(path.toFile()).use { zip -> zip.entries().toList().map { it.name } }

    private fun read(
        path: Path,
        name: String,
    ): String = ZipFile(path.toFile()).use { zip -> zip.getInputStream(zip.getEntry(name)).readBytes().decodeToString() }

    @Test
    fun `cbz entry names sort in reading order`() {
        val file = write(job(ComicExportFormat.CbzSingle, comics())).single()
        val pictures = names(file).filter { it != "ComicInfo.xml" }
        assertEquals(12, pictures.size)
        assertEquals(pictures, pictures.sorted())
        assertEquals("c0001_p001.jpg", pictures.first())
        assertEquals("c0006_p002.jpg", pictures.last())
    }

    @Test
    fun `cbz is a flat archive of stored entries with no data descriptors and no folders`() {
        val file = write(job(ComicExportFormat.CbzSingle, comics())).single()
        ZipFile(file.toFile()).use { zip ->
            for (entry in zip.entries().toList()) {
                assertEquals(ZipEntry.STORED, entry.method, entry.name)
                assertFalse(entry.isDirectory, entry.name)
                assertFalse('/' in entry.name, entry.name)
                assertEquals(entry.size, entry.compressedSize)
            }
        }
        // Bit 3 of the general purpose flag marks a data descriptor: the first local header must not set it.
        val head = file.toFile().readBytes()
        assertEquals(0, (head[6].toInt() and 0x08))
        assertTrue(file.name.endsWith(".cbz"))
    }

    @Test
    fun `cbz holds the cover first and every page reads back`() {
        val cover = page("cover")
        val file = write(job(ComicExportFormat.CbzSingle, comics()).copy(coverPath = cover)).single()
        val pictures = names(file).filter { it != "ComicInfo.xml" }
        assertEquals("c0000_cover.jpg", pictures.first())
        assertEquals(pictures, pictures.sorted())
        ZipFile(file.toFile()).use { zip ->
            assertEquals(jpeg(10, 20).toList(), zip.getInputStream(zip.getEntry("c0003_p002.jpg")).readBytes().toList())
        }
    }

    @Test
    fun `comic epub spine and contents follow the order given with zero padded names`() {
        val file = write(job(ComicExportFormat.Epub, comics())).single()
        val opf = read(file, "OEBPS/content.opf")
        val spine = Regex("idref=\"([^\"]+)\"").findAll(opf.substringAfter("<spine")).map { it.groupValues[1] }.toList()
        val chapters = spine.filter { it.startsWith("chapter-") }
        assertEquals((1..6).map { "chapter-${it.toString().padStart(4, '0')}" }, chapters)
        val pages = spine.filter { it.startsWith("page-c0") }
        assertEquals(pages.sorted(), pages)
        val nav = read(file, "OEBPS/nav.xhtml")
        val labels = numbers.map { nav.indexOf("Chapter $it<") }
        assertTrue(labels.all { it >= 0 })
        assertEquals(labels.sorted(), labels)
        val contents = read(file, "OEBPS/pages/contents.xhtml")
        val inContents = numbers.map { contents.indexOf("Chapter $it<") }
        assertEquals(inContents.sorted(), inContents)
    }

    @Test
    fun `novel epub spine and contents follow the order given`() {
        val file = write(job(null, novel())).single()
        val opf = read(file, "OEBPS/content.opf")
        val spine = Regex("idref=\"([^\"]+)\"").findAll(opf.substringAfter("<spine")).map { it.groupValues[1] }.toList()
        assertEquals((1..6).map { "ch${it.toString().padStart(4, '0')}" }, spine.filter { it.startsWith("ch0") })
        val nav = read(file, "OEBPS/nav.xhtml")
        val at = numbers.map { nav.indexOf("Chapter $it<") }
        assertTrue(at.all { it >= 0 })
        assertEquals(at.sorted(), at)
    }

    @Test
    fun `one file per chapter writes one cbz for each with zero padded numbers`() {
        val files = write(job(ComicExportFormat.CbzSingle, comics(), perChapter = true))
        assertEquals(numbers.map { "My Title - ${it.toString().padStart(4, '0')}.cbz" }, files.map { it.name })
        assertEquals(files.map { it.name }, files.map { it.name }.sorted())
        for (file in files) assertEquals(2, names(file).count { it.endsWith(".jpg") })
    }

    @Test
    fun `one file per chapter writes one epub for each titled with its chapter`() {
        val files = write(job(ComicExportFormat.Epub, comics(), perChapter = true))
        assertEquals(numbers.map { "My Title - ${it.toString().padStart(4, '0')}.epub" }, files.map { it.name })
        assertEquals("mimetype", names(files.first()).first())
        assertTrue("My Title - Chapter 2" in read(files.first(), "OEBPS/content.opf"))
        val ids = files.map { Regex("<dc:identifier[^>]*>([^<]+)<").find(read(it, "OEBPS/content.opf"))!!.groupValues[1] }
        assertEquals(files.size, ids.toSet().size)
    }

    @Test
    fun `one file per chapter works for novels in epub and text`() {
        val epubs = write(job(null, novel(), perChapter = true))
        assertEquals(numbers.map { "My Title - ${it.toString().padStart(4, '0')}.epub" }, epubs.map { it.name })
        assertTrue("Words of n0." in read(epubs.first(), "OEBPS/text/ch0001.xhtml"))
        fileSystem.deleteRecursively(root / "out")
        val texts = write(job(null, novel(), perChapter = true, novelFormat = NovelExportFormat.Text))
        assertEquals(numbers.map { "My Title - ${it.toString().padStart(4, '0')}.txt" }, texts.map { it.name })
    }

    @Test
    fun `one file per chapter numbers titled chapters by their place`() {
        val files = write(job(ComicExportFormat.Epub, comics(listOf("Zebra", "Apple", "Mango")), perChapter = true))
        assertEquals(listOf("My Title - 0001.epub", "My Title - 0002.epub", "My Title - 0003.epub"), files.map { it.name })
    }

    @Test
    fun `one file per chapter keeps decimal chapters between their neighbours`() {
        val files = write(job(ComicExportFormat.CbzSingle, comics(listOf("Chapter 12", "Chapter 12.5", "Chapter 13")), perChapter = true))
        assertEquals(listOf("My Title - 0012.cbz", "My Title - 0012.5.cbz", "My Title - 0013.cbz"), files.map { it.name })
    }

    @Test
    fun `the zip of pictures per chapter writes zips`() {
        val files = write(job(ComicExportFormat.ImageZip, comics(), perChapter = true))
        assertEquals(numbers.size, files.size)
        assertTrue(files.all { it.name.endsWith(".zip") })
    }
}
