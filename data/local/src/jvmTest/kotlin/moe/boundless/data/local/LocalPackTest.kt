package moe.boundless.data.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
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
import kotlin.test.assertTrue
import kotlin.time.Clock

class LocalPackTest {
    private val fileSystem = FileSystem.SYSTEM
    private val temp: Path = Files.createTempDirectory("boundless-local-pack").toString().toPath()
    private val library: LocalLibrary =
        SqlLocalLibrary(BoundlessDatabase(createInMemoryDriver()), TestDispatcherProvider(Dispatchers.Unconfined))
    private val files = LocalFiles(temp / "local_imports", fileSystem)
    private val pack = DefaultLocalPack(library, files, fileSystem)
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(60)
    private val rasterizer =
        object : PdfRasterizer {
            override suspend fun pageCount(file: Path): Int? = 2

            override suspend fun renderPage(
                file: Path,
                pageNumber: Int,
                maxDimension: Int,
            ): ByteArray? = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), pageNumber.toByte()) + ByteArray(40)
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

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(temp)
    }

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

    @Test
    fun `a comic packs, is removed, and comes back with its chapters and pages`() =
        runTest {
            val id =
                (
                    importer().import(
                        listOf(cbz("Chapter 1.cbz", "1.jpg", "2.jpg"), cbz("Chapter 2.cbz", "1.jpg")),
                        ImportTarget.NewTitle("My Comic"),
                    ) as Outcome.Success
                ).value.seriesId
            val before = library.chapters(id)
            val target = temp / "out" / "comic.zip"
            fileSystem.createDirectories(target.parent!!)

            assertIs<Outcome.Success<Unit>>(pack.pack(id, target))
            library.removeSeries(id)
            files.deleteSeries(id)
            assertFalse(pack.has(id))

            assertEquals(LocalPackRestore.Added, (pack.restore(target) as Outcome.Success).value)

            assertEquals("My Comic", library.series(id)?.title)
            assertEquals(before.map { it.id to it.number }, library.chapters(id).map { it.id to it.number })
            assertEquals(3, before.sumOf { files.pageFiles(files.chapterDir(id, it.id)).size })
            assertEquals(3, library.chapters(id).sumOf { files.pageFiles(files.chapterDir(id, it.id)).size })
            assertFalse(fileSystem.exists(files.seriesDir(id) / "boundless-series.json"))
        }

    @Test
    fun `restoring a title that is already here changes nothing`() =
        runTest {
            val id =
                (
                    importer().import(
                        listOf(cbz("Chapter 1.cbz", "1.jpg")),
                        ImportTarget.NewTitle("Here"),
                    ) as Outcome.Success
                ).value.seriesId
            val target = temp / "here.zip"
            pack.pack(id, target)

            assertEquals(LocalPackRestore.AlreadyHere, (pack.restore(target) as Outcome.Success).value)
            assertEquals(1, library.chapters(id).size)
        }

    @Test
    fun `a pdf is packed without the pages that are drawn again`() =
        runTest {
            val id =
                (
                    importer(
                        rasterizer,
                    ).import(
                        listOf(pick("book.pdf", "%PDF-1.4 content".encodeToByteArray())),
                        ImportTarget.NewTitle("Book"),
                    ) as Outcome.Success
                ).value.seriesId
            val chapter = library.chapters(id).single()
            val dir = files.chapterDir(id, chapter.id)
            fileSystem.write(dir / LocalCovers.pageName(1)) { write(ByteArray(10)) }
            fileSystem.write(dir / (LocalCovers.pageName(2) + ".part")) { write(ByteArray(10)) }
            val target = temp / "book.zip"
            pack.pack(id, target)

            library.removeSeries(id)
            files.deleteSeries(id)
            pack.restore(target)

            assertTrue(fileSystem.exists(dir / DefaultLocalImporter.PDF_SOURCE))
            assertFalse(fileSystem.exists(dir / LocalCovers.pageName(1)))
            assertFalse(fileSystem.exists(dir / (LocalCovers.pageName(2) + ".part")))
        }

    @Test
    fun `the signature changes with the title and not otherwise`() =
        runTest {
            val id =
                (
                    importer().import(
                        listOf(cbz("Chapter 1.cbz", "1.jpg")),
                        ImportTarget.NewTitle("Old"),
                    ) as Outcome.Success
                ).value.seriesId
            val first = pack.entries().single()
            assertEquals(first.signature, pack.entries().single().signature)

            library.updateDetails(id, "New", null, null)

            assertTrue(first.signature != pack.entries().single().signature)
            assertEquals("New", pack.entries().single().title)
        }

    @Test
    fun `a file that is not a copy is refused`() =
        runTest {
            val junk = temp / "junk.zip"
            fileSystem.write(junk) { write(jpeg) }

            assertIs<Outcome.Failure>(pack.restore(junk))
        }
}
