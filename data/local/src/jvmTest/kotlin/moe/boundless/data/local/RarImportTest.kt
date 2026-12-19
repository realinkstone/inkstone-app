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
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

/** A CBR becomes a comic chapter when the platform can unpack it, and says why when it cannot. */
class RarImportTest {
    private val fileSystem = FileSystem.SYSTEM
    private val temp: Path = Files.createTempDirectory("boundless-rar").toString().toPath()
    private val picks: Path = temp / "picked"
    private val library: LocalLibrary =
        SqlLocalLibrary(BoundlessDatabase(createInMemoryDriver()), TestDispatcherProvider(Dispatchers.Unconfined))
    private val files = LocalFiles(temp / "local_imports", fileSystem)
    private var counter = 0
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(60)

    /** An extractor that writes [entries] the way a platform does: through [RarEntries.target], skipping what it refuses. */
    private class Scripted(
        private val entries: List<Pair<String, ByteArray>>,
        private val failure: RarException? = null,
    ) : RarExtractor {
        var extracted = 0

        override fun extract(
            archive: Path,
            destination: Path,
        ): Long {
            extracted++
            failure?.let { throw it }
            var written = 0L
            for ((name, bytes) in entries) {
                val target = RarEntries.target(destination.toString(), name)?.toPath() ?: continue
                target.parent?.let { FileSystem.SYSTEM.createDirectories(it) }
                FileSystem.SYSTEM.write(target) { write(bytes) }
                written += bytes.size
            }
            return written
        }
    }

    private object FixedClock : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(1_000_000)
    }

    private fun importer(rar: RarExtractor?): LocalImporter =
        DefaultLocalImporter(
            fileSystem = fileSystem,
            files = files,
            library = library,
            covers = LocalCovers(fileSystem, files, library, null),
            pdf = null,
            rar = rar,
            clock = FixedClock,
            dispatchers = TestDispatcherProvider(Dispatchers.Unconfined),
            errorLog = InMemoryErrorLog(),
            newId = { "id${counter++}" },
        )

    private fun pickRar(name: String = "Chapter 3.cbr"): PickedFile {
        fileSystem.createDirectories(picks)
        val path = picks / name
        fileSystem.write(path) { write("Rar!\u001A\u0007\u0001\u0000....".encodeToByteArray()) }
        return PickedFile(name, path)
    }

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(temp)
    }

    @Test
    fun `a CBR is a comic chapter whose pages are its pictures`() =
        runTest {
            val rar = Scripted(listOf("p2.jpg" to jpeg, "p10.jpg" to jpeg, "p1.jpg" to jpeg, "notes.txt" to byteArrayOf(1)))
            val report = assertIs<Outcome.Success<ImportReport>>(importer(rar).import(listOf(pickRar()), ImportTarget.NewTitle("T"))).value

            assertEquals(1, report.imported)
            assertEquals(1, rar.extracted)
            val series = assertNotNull(library.series(report.seriesId))
            assertEquals(LocalMedium.Comics, series.medium)
            val chapter = library.chapters(report.seriesId).single()
            assertEquals(ImportedFormat.Cbr, chapter.format)
            assertEquals(3, chapter.pageCount)
            assertEquals("Chapter 3", chapter.title)
            assertEquals(
                listOf("p1.jpg", "p2.jpg", "p10.jpg"),
                files.pageFiles(files.chapterDir(report.seriesId, chapter.id)).map { it.name },
            )
        }

    @Test
    fun `pictures in folders of the archive are pages and the hidden metadata is not`() =
        runTest {
            val rar =
                Scripted(
                    listOf(
                        "vol1/001.jpg" to jpeg,
                        "vol1/002.jpg" to jpeg,
                        "__MACOSX/vol1/._001.jpg" to jpeg,
                        ".DS_Store" to byteArrayOf(0),
                    ),
                )
            val report = assertIs<Outcome.Success<ImportReport>>(importer(rar).import(listOf(pickRar()), ImportTarget.NewTitle("T"))).value

            assertEquals(2, library.chapters(report.seriesId).single().pageCount)
        }

    @Test
    fun `an entry that climbs out of the folder is never written`() =
        runTest {
            val rar = Scripted(listOf("../../escape.jpg" to jpeg, "/abs/evil.jpg" to jpeg, "ok.jpg" to jpeg))
            val report = assertIs<Outcome.Success<ImportReport>>(importer(rar).import(listOf(pickRar()), ImportTarget.NewTitle("T"))).value

            assertEquals(1, library.chapters(report.seriesId).single().pageCount)
            assertTrue(!fileSystem.exists(temp / "escape.jpg"))
            assertTrue(!fileSystem.exists("/abs/evil.jpg".toPath()))
        }

    @Test
    fun `an archive with no pictures is skipped with that reason`() =
        runTest {
            val outcome = importer(Scripted(listOf("readme.txt" to byteArrayOf(1)))).import(listOf(pickRar()), ImportTarget.NewTitle("T"))

            val failure = assertIs<Outcome.Failure>(outcome).error
            assertEquals("This archive has no pictures in it.", (failure as AppError.InvalidInput).message)
        }

    @Test
    fun `a password protected archive says so and the rest of the pick still goes in`() =
        runTest {
            val locked = Scripted(emptyList(), RarException(RarEntries.PASSWORD_MESSAGE))
            val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(40)
            fileSystem.createDirectories(picks)
            fileSystem.write(picks / "page.png") { write(png) }
            val outcome =
                importer(
                    locked,
                ).import(listOf(pickRar("locked.cbr"), PickedFile("page.png", picks / "page.png")), ImportTarget.NewTitle("T"))

            val report = assertIs<Outcome.Success<ImportReport>>(outcome).value
            assertEquals(1, report.imported)
            assertEquals(mapOf("locked.cbr" to RarEntries.PASSWORD_MESSAGE), report.skipped.associate { it.name to it.reason })
        }

    @Test
    fun `without an extractor a CBR is reported as not importable yet`() =
        runTest {
            val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(40)
            fileSystem.createDirectories(picks)
            fileSystem.write(picks / "page.png") { write(png) }
            val outcome = importer(null).import(listOf(pickRar(), PickedFile("page.png", picks / "page.png")), ImportTarget.NewTitle("T"))

            val report = assertIs<Outcome.Success<ImportReport>>(outcome).value
            assertEquals("CBR (RAR) files can't be imported yet. Convert it to CBZ first.", report.skipped.single().reason)
        }

    @Test
    fun `the destination of an entry is below the folder, or nothing`() {
        assertEquals("/d/a/b.jpg", RarEntries.target("/d", "a/b.jpg"))
        assertEquals("/d/a/b.jpg", RarEntries.target("/d/", "a\\b.jpg"))
        assertNull(RarEntries.target("/d", ""))
        assertNull(RarEntries.target("/d", "../x.jpg"))
        assertNull(RarEntries.target("/d", "/x.jpg"))
        assertNull(RarEntries.target("/d", "a/../../x.jpg"))
        assertNull(RarEntries.target("/d", "__MACOSX/a.jpg"))
        assertNull(RarEntries.target("/d", "a/.hidden.jpg"))
        assertNull(RarEntries.target("/d", "///"))
    }
}
