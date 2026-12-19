package moe.boundless.data.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.local.folders.DefaultFolderScanner
import moe.boundless.data.local.folders.FolderAccess
import moe.boundless.data.local.folders.FolderAccessError
import moe.boundless.data.local.folders.FolderAccessException
import moe.boundless.data.local.folders.FolderBackend
import moe.boundless.data.local.folders.FolderGrant
import moe.boundless.data.local.folders.FolderKind
import moe.boundless.data.local.folders.FolderScanStatus
import moe.boundless.data.local.folders.FolderState
import moe.boundless.data.local.folders.PathFolderAccess
import moe.boundless.data.local.folders.SkippedEntry
import moe.boundless.data.local.folders.SqlWatchedFolders
import moe.boundless.data.local.folders.WatchedFolder
import moe.boundless.data.local.folders.WatchedFolders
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class FolderScannerTest {
    private val fileSystem = FileSystem.SYSTEM
    private val temp: Path = Files.createTempDirectory("boundless-folder").toString().toPath()
    private val watched: Path = temp / "watched"
    private val root: Path = temp / "local_imports"
    private val dispatchers = TestDispatcherProvider(Dispatchers.Unconfined)
    private val database = BoundlessDatabase(createInMemoryDriver())
    private val library: LocalLibrary = SqlLocalLibrary(database, dispatchers)
    private val files = LocalFiles(root, fileSystem)
    private val clock = TickingClock()
    private var counter = 0
    private val folders: WatchedFolders = SqlWatchedFolders(database, dispatchers, clock) { "folder${counter++}" }
    private val importer =
        DefaultLocalImporter(
            fileSystem = fileSystem,
            files = files,
            library = library,
            covers = LocalCovers(fileSystem, files, library, null),
            pdf = null,
            rar = null,
            clock = clock,
            dispatchers = dispatchers,
            errorLog = InMemoryErrorLog(),
        )
    private var failOpen: FolderAccessException? = null
    private val backend =
        object : FolderBackend {
            override suspend fun open(folder: WatchedFolder): FolderAccess {
                failOpen?.let { throw it }
                return PathFolderAccess(fileSystem, watched)
            }

            override suspend fun forget(folder: WatchedFolder) = Unit
        }
    private val scanner =
        DefaultFolderScanner(
            folders,
            library,
            importer,
            files,
            LocalCovers(fileSystem, files, library, null),
            backend,
            fileSystem,
            clock,
            dispatchers,
            InMemoryErrorLog(),
        )

    init {
        fileSystem.createDirectories(watched)
    }

    @AfterTest
    fun cleanUp() {
        fileSystem.deleteRecursively(temp)
    }

    private class TickingClock : Clock {
        var millis = 1_000_000L

        override fun now(): Instant = Instant.fromEpochMilliseconds(millis)
    }

    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(60) { it.toByte() }

    private fun cbz(
        relative: String,
        pages: Int = 2,
        modified: Long = 1_700_000_000_000,
    ) {
        val out = java.io.ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            repeat(pages) { index ->
                zip.putNextEntry(ZipEntry("${index + 1}.jpg"))
                zip.write(jpeg)
                zip.closeEntry()
            }
        }
        write(relative, out.toByteArray(), modified)
    }

    private fun write(
        relative: String,
        bytes: ByteArray,
        modified: Long = 1_700_000_000_000,
    ) {
        val path = watched / relative
        path.parent?.let { fileSystem.createDirectories(it) }
        fileSystem.write(path) { write(bytes) }
        java.io.File(path.toString()).setLastModified(modified)
    }

    private suspend fun grant(): WatchedFolder {
        val added = folders.add(FolderGrant("Library", FolderKind.Path, watched.toString(), null, watched.toString(), watched.toString()))
        return added.folder
    }

    @Test
    fun aFirstScanImportsTitlesAndChaptersAndTiesThemToTheFolder() =
        runTest {
            cbz("Series/ch1.cbz")
            cbz("Series/ch2.cbz")
            val folder = grant()
            scanner.scan(folder.id, manual = true)

            val series = library.seriesForFolder(folder.id).single()
            assertEquals("Series", series.title)
            assertEquals("Series", series.sourceDirKey)
            val chapters = library.chaptersForFolder(folder.id)
            assertEquals(2, chapters.size)
            assertTrue(chapters.all { it.sourceKey != null && it.sourceFingerprint != null && !it.sourceMissing })
            assertEquals(listOf(1.0, 2.0), library.chapters(series.id).map { it.number })
            val after = folders.byId(folder.id)!!
            assertEquals(FolderState.Ok, after.state)
            assertEquals(FolderScanStatus.Ok, after.lastScanStatus)
            assertEquals(2, after.lastReport?.added)
        }

    @Test
    fun aSecondScanOfAnUnchangedFolderChangesNothing() =
        runTest {
            cbz("Series/ch1.cbz")
            val folder = grant()
            scanner.scan(folder.id, manual = true)
            val before = library.chaptersForFolder(folder.id)
            scanner.scan(folder.id)
            assertEquals(before, library.chaptersForFolder(folder.id))
            assertEquals(0, folders.byId(folder.id)!!.lastReport?.added)
        }

    @Test
    fun aFileRemovedFromTheFolderIsFlaggedMissingAndKeptThenRestoredWhenItReturns() =
        runTest {
            cbz("Series/ch1.cbz")
            cbz("Series/ch2.cbz")
            val folder = grant()
            scanner.scan(folder.id, manual = true)
            fileSystem.delete(watched / "Series/ch2.cbz")
            scanner.scan(folder.id)
            val missing = library.chaptersForFolder(folder.id).filter { it.sourceMissing }
            assertEquals(listOf("Series/ch2.cbz"), missing.map { it.sourceKey })
            assertTrue(files.pageFiles(files.chapterDir(missing.single().seriesId, missing.single().id)).isNotEmpty())
            cbz("Series/ch2.cbz")
            scanner.scan(folder.id)
            assertTrue(library.chaptersForFolder(folder.id).none { it.sourceMissing })
            assertEquals(1, folders.byId(folder.id)!!.lastReport?.restored)
        }

    @Test
    fun aRenamedFileKeepsItsChapterId() =
        runTest {
            cbz("Series/old.cbz")
            val folder = grant()
            scanner.scan(folder.id, manual = true)
            val before = library.chaptersForFolder(folder.id).single()
            fileSystem.atomicMove(watched / "Series/old.cbz", watched / "Series/new.cbz")
            scanner.scan(folder.id)
            val after = library.chaptersForFolder(folder.id).single()
            assertEquals(before.id, after.id)
            assertEquals("Series/new.cbz", after.sourceKey)
            assertFalse(after.sourceMissing)
        }

    @Test
    fun aChangedFileIsImportedAgainInPlaceWithTheSameIdAndNumber() =
        runTest {
            cbz("Series/ch1.cbz", pages = 2)
            val folder = grant()
            scanner.scan(folder.id, manual = true)
            val before = library.chaptersForFolder(folder.id).single()
            cbz("Series/ch1.cbz", pages = 5, modified = 1_800_000_000_000)
            scanner.scan(folder.id)
            val after = library.chaptersForFolder(folder.id).single()
            assertEquals(before.id, after.id)
            assertEquals(before.number, after.number)
            assertEquals(5, after.pageCount)
            assertEquals(5, files.pageFiles(files.chapterDir(after.seriesId, after.id)).size)
            assertNotNull(folders.byId(folder.id)!!.lastReport)
            assertEquals(1, folders.byId(folder.id)!!.lastReport?.updated)
        }

    @Test
    fun aTitleTheReaderDeletedIsNotBroughtBack() =
        runTest {
            cbz("Series/ch1.cbz")
            val folder = grant()
            scanner.scan(folder.id, manual = true)
            val series = library.seriesForFolder(folder.id).single()
            folders.ignoreSeries(folder.id, series.id)
            library.removeSeries(series.id)
            files.deleteSeries(series.id)
            scanner.scan(folder.id, manual = true)
            assertTrue(library.seriesForFolder(folder.id).isEmpty())
        }

    @Test
    fun aBrokenFileIsReportedOnceAndNotTriedAgainUntilItChangesOrTheReaderAsks() =
        runTest {
            cbz("Series/ch1.cbz")
            write("Series/bad.cbz", byteArrayOf(1, 2, 3, 4))
            val folder = grant()
            scanner.scan(folder.id, manual = true)
            val first = folders.byId(folder.id)!!
            assertEquals(1, first.lastReport?.failed)
            assertEquals(FolderScanStatus.Partial, first.lastScanStatus)
            assertEquals(1, first.skipped.getValue("Series/bad.cbz").failCount)
            scanner.scan(folder.id)
            assertEquals(0, folders.byId(folder.id)!!.lastReport?.failed)
            scanner.scan(folder.id, manual = true)
            assertEquals(
                2,
                folders
                    .byId(folder.id)!!
                    .skipped
                    .getValue("Series/bad.cbz")
                    .failCount,
            )
        }

    @Test
    fun aRevokedFolderNeedsReauthAndKeepsItsTitles() =
        runTest {
            cbz("Series/ch1.cbz")
            val folder = grant()
            scanner.scan(folder.id, manual = true)
            failOpen = FolderAccessException(FolderAccessError.Revoked, "Access to this folder was denied.")
            scanner.scan(folder.id)
            val after = folders.byId(folder.id)!!
            assertEquals(FolderState.NeedsReauth, after.state)
            assertEquals("Access to this folder was denied.", after.lastError)
            assertEquals(1, library.seriesForFolder(folder.id).size)
        }

    @Test
    fun removingAFolderCanKeepOrDeleteItsTitles() =
        runTest {
            cbz("A/ch1.cbz")
            val folder = grant()
            scanner.scan(folder.id, manual = true)
            val series = library.seriesForFolder(folder.id).single()
            scanner.removeFolder(folder.id, deleteCopies = false)
            assertNull(folders.byId(folder.id))
            assertNotNull(library.series(series.id))
            assertNull(library.series(series.id)?.sourceFolderId)

            val again = grant()
            assertEquals(folder.id, again.id)
            scanner.scan(again.id, manual = true)
            assertEquals(series.id, library.seriesForFolder(again.id).single().id)
            scanner.removeFolder(again.id, deleteCopies = true)
            assertNull(library.series(series.id))
        }

    @Test
    fun chaptersWhoseFileIsGoneCanBeRemovedWithTheirCopies() =
        runTest {
            cbz("Series/ch1.cbz")
            cbz("Series/ch2.cbz")
            val folder = grant()
            scanner.scan(folder.id, manual = true)
            fileSystem.delete(watched / "Series/ch2.cbz")
            scanner.scan(folder.id)
            assertEquals(1, scanner.removeMissingChapters(folder.id))
            assertEquals(1, library.chaptersForFolder(folder.id).size)
        }

    @Test
    fun theSameFolderPickedTwiceIsOneFolder() =
        runTest {
            val first = grant()
            val second =
                folders.add(
                    FolderGrant("Library", FolderKind.Path, watched.toString(), null, watched.toString(), watched.toString()),
                )
            assertFalse(second.added)
            assertEquals(first.id, second.folder.id)
        }

    // An EPUB of nothing but pictures: one spine document and one jpeg for each page, as a manga volume is made.
    private fun mangaEpub(
        relative: String,
        pages: Int = 6,
        modified: Long = 1_700_000_000_000,
    ) {
        val manifest = StringBuilder()
        val spine = StringBuilder()
        val out = java.io.ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun entry(
                name: String,
                bytes: ByteArray,
            ) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            entry(
                "META-INF/container.xml",
                """<container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>""".encodeToByteArray(),
            )
            for (n in 1..pages) {
                manifest.append("""<item id="p$n" href="p$n.xhtml" media-type="application/xhtml+xml"/>""")
                spine.append("""<itemref idref="p$n"/>""")
                entry("OEBPS/p$n.xhtml", """<html><body><div><img src="images/p$n.jpg"/></div></body></html>""".encodeToByteArray())
                entry("OEBPS/images/p$n.jpg", jpeg + byteArrayOf(n.toByte()))
            }
            entry(
                "OEBPS/content.opf",
                (
                    """<package xmlns="http://www.idpf.org/2007/opf"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">""" +
                        """<dc:title>Volume</dc:title></metadata><manifest>$manifest</manifest><spine>$spine</spine></package>"""
                ).encodeToByteArray(),
            )
        }
        write(relative, out.toByteArray(), modified)
    }

    private fun textEpub(
        relative: String,
        modified: Long = 1_700_000_000_000,
    ) {
        val out = java.io.ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun entry(
                name: String,
                text: String,
            ) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.encodeToByteArray())
                zip.closeEntry()
            }
            entry("META-INF/container.xml", """<container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>""")
            entry(
                "OEBPS/content.opf",
                """<package xmlns="http://www.idpf.org/2007/opf"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">""" +
                    """<dc:title>Tale</dc:title></metadata><manifest>""" +
                    """<item id="a" href="a.xhtml" media-type="application/xhtml+xml"/></manifest>""" +
                    """<spine><itemref idref="a"/></spine></package>""",
            )
            entry("OEBPS/a.xhtml", "<html><body><p>${"words ".repeat(80)}</p></body></html>")
        }
        write(relative, out.toByteArray(), modified)
    }

    // The scanner with an importer that counts how many books it was asked to look inside.
    private fun countingScanner(counter: IntArray): DefaultFolderScanner {
        val counting =
            object : ChapterImporter by importer {
                override suspend fun pictureBook(
                    path: Path,
                    name: String,
                ): Boolean {
                    counter[0]++
                    return importer.pictureBook(path, name)
                }
            }
        return DefaultFolderScanner(
            folders,
            library,
            counting,
            files,
            LocalCovers(fileSystem, files, library, null),
            backend,
            fileSystem,
            clock,
            dispatchers,
            InMemoryErrorLog(),
        )
    }

    @Test
    fun aPictureEpubBesideComicsIsAComicChapterOfTheSameTitle() =
        runTest {
            cbz("Series/ch1.cbz")
            mangaEpub("Series/Vol 2.epub", pages = 6)
            val folder = grant()
            scanner.scan(folder.id, manual = true)

            val series = library.seriesForFolder(folder.id).single()
            assertEquals("Series", series.title)
            assertEquals(LocalMedium.Comics, series.medium)
            val chapters = library.chapters(series.id)
            assertEquals(listOf("ch1", "Vol 2"), chapters.map { it.title })
            val volume = chapters.last()
            assertEquals(ImportedFormat.Image, volume.format)
            assertFalse(volume.isProse)
            assertEquals(6, volume.pageCount)
            assertEquals(6, files.pageFiles(files.chapterDir(series.id, volume.id)).size)
            assertEquals(0, folders.byId(folder.id)!!.lastReport?.failed)
        }

    @Test
    fun aPictureEpubAtTheTopIsAComicTitleAndATextEpubStaysANovel() =
        runTest {
            mangaEpub("Manga.epub")
            textEpub("Tale.epub")
            val folder = grant()
            scanner.scan(folder.id, manual = true)

            val byTitle = library.seriesForFolder(folder.id).associateBy { it.title }
            assertEquals(LocalMedium.Comics, byTitle.getValue("Manga").medium)
            assertEquals(LocalMedium.Novel, byTitle.getValue("Tale").medium)
        }

    @Test
    fun aPictureEpubAlreadyImportedIsNotOpenedAgainAndAChangedOneIsReplacedInPlace() =
        runTest {
            mangaEpub("Series/Vol 1.epub", pages = 4)
            val looks = intArrayOf(0)
            val counting = countingScanner(looks)
            val folder = grant()
            counting.scan(folder.id, manual = true)
            assertEquals(1, looks[0])
            val before = library.chaptersForFolder(folder.id).single()

            counting.scan(folder.id)
            assertEquals(1, looks[0])
            assertEquals(listOf(before), library.chaptersForFolder(folder.id))

            mangaEpub("Series/Vol 1.epub", pages = 7, modified = 1_800_000_000_000)
            counting.scan(folder.id)
            val after = library.chaptersForFolder(folder.id).single()
            assertEquals(before.id, after.id)
            assertEquals(7, after.pageCount)
            assertEquals(1, looks[0])
        }

    @Test
    fun aPictureEpubAnEarlierVersionRefusedIsTriedAgain() =
        runTest {
            mangaEpub("Series/Vol 1.epub", pages = 4, modified = 1_700_000_000_000)
            val folder = grant()
            val size = fileSystem.metadata(watched / "Series/Vol 1.epub").size
            folders.update(folder.id) {
                it.copy(
                    skipped =
                        mapOf(
                            "Series/Vol 1.epub" to
                                SkippedEntry("$size:1700000000000", "\"Vol 1.epub\" is a comic but its folder holds novels."),
                        ),
                )
            }
            scanner.scan(folder.id)
            assertEquals(4, library.chaptersForFolder(folder.id).single().pageCount)
            assertTrue(folders.byId(folder.id)!!.skipped.isEmpty())
        }
}
