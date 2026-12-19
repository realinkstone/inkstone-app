package moe.boundless.desktop

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.ComicExportFormat
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import moe.boundless.data.downloads.DownloadFiles
import moe.boundless.data.downloads.DownloadRequest
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.desktop.app.DataServices
import moe.boundless.desktop.app.desktopReportHeader
import moe.boundless.desktop.app.startDesktopGraph
import moe.boundless.desktop.platform.DesktopFolders
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.platform.Notifier
import moe.boundless.feature.backup.screen.BackupEvent
import moe.boundless.feature.backup.screen.BackupViewModel
import moe.boundless.feature.downloads.engine.DownloadEngine
import moe.boundless.feature.downloads.export.ExportEvent
import moe.boundless.feature.downloads.export.ExportPhase
import moe.boundless.feature.downloads.export.ExportTarget
import moe.boundless.feature.downloads.export.ExportViewModel
import moe.boundless.feature.downloads.export.ExportedFile
import moe.boundless.feature.downloads.screen.DownloadQueueViewModel
import moe.boundless.feature.downloads.screen.DownloadsEvent
import moe.boundless.feature.downloads.screen.DownloadsViewModel
import moe.boundless.feature.settings.errorlog.ErrorLogViewModel
import moe.boundless.feature.settings.local.ImportPhase
import moe.boundless.feature.settings.local.LocalFilesEvent
import moe.boundless.feature.settings.local.LocalFilesViewModel
import moe.boundless.feature.settings.local.PickedPath
import moe.boundless.feature.settings.local.folders.FolderPick
import moe.boundless.feature.settings.local.folders.FolderPickKind
import moe.boundless.feature.settings.local.folders.LibraryFoldersEvent
import moe.boundless.feature.settings.local.folders.LibraryFoldersViewModel
import moe.boundless.feature.settings.network.NetworkViewModel
import moe.boundless.feature.settings.network.security.SecurityChecksViewModel
import moe.boundless.feature.settings.storage.StorageEvent
import moe.boundless.feature.settings.storage.StorageViewModel
import org.koin.core.Koin
import org.koin.core.parameter.ParametersDefinition
import org.koin.core.parameter.parametersOf
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.writeBytes
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * The data pages over the production object graph on a real folder: the platform edges they depend on (the folder of imported titles,
 * the backup folders and cipher, the storage probe, the folder scanner, the download engine) are the ones of the app, so a holder
 * opens and does its work the way the page asks it to.
 */
@OptIn(ExperimentalCoroutinesApi::class, kotlin.io.path.ExperimentalPathApi::class)
class DataGraphTest {
    private lateinit var root: Path
    private lateinit var paths: DesktopPaths
    private var koin: Koin? = null
    private val stores = mutableListOf<ViewModelStore>()

    @BeforeTest
    fun start() {
        TestMain.set()
        root = Files.createTempDirectory("boundless-data")
        paths = DesktopPaths(root.resolve("Boundless"))
        koin = startDesktopGraph(paths, desktopReportHeader())
    }

    @AfterTest
    fun stop() {
        stores.forEach { it.clear() }
        koin?.close()
        TestMain.reset()
        repeat(DELETE_TRIES) { attempt ->
            if (runCatching { root.deleteRecursively() }.isSuccess) return
            if (attempt < DELETE_TRIES - 1) Thread.sleep(DELETE_WAIT_MILLIS)
        }
        root.deleteRecursively()
    }

    private inline fun <reified T : ViewModel> holder(noinline parameters: ParametersDefinition? = null): T {
        val store = ViewModelStore().also(stores::add)
        val factory = viewModelFactory { addInitializer(T::class) { koin!!.get<T>(parameters = parameters) } }
        return ViewModelProvider.create(store, factory)[T::class]
    }

    private fun <T> waiting(block: suspend () -> T): T = runBlocking { withTimeout(30.seconds) { block() } }

    @Test
    fun `every holder of the data pages opens`() {
        holder<DownloadsViewModel>()
        holder<DownloadQueueViewModel>()
        holder<StorageViewModel>()
        holder<ErrorLogViewModel>()
        holder<NetworkViewModel>()
        holder<SecurityChecksViewModel>()
        holder<LocalFilesViewModel>()
        holder<LibraryFoldersViewModel>()
        holder<BackupViewModel>()
        holder<ExportViewModel> { parametersOf(ExportTarget(SeriesRef("alpha", "m1"), "Title", null, isNovel = false)) }
    }

    @Test
    fun `the downloads page loads and a setting is kept`() {
        val downloads = holder<DownloadsViewModel>()
        waiting { downloads.state.first { it.isLoaded } }

        downloads.onEvent(DownloadsEvent.SetPageThreads(5))

        assertEquals(5, waiting { downloads.state.first { it.settings.pageThreads == 5 } }.settings.pageThreads)
    }

    @Test
    fun `the storage page counts the cache and empties it`() {
        val images = paths.cacheDirectory.resolve("images").also { it.createDirectories() }
        images.resolve("a.bin").writeBytes(ByteArray(1_000))
        images.resolve("b.bin").writeBytes(ByteArray(500))
        val storage = holder<StorageViewModel>()

        assertEquals(1_500L, waiting { storage.state.first { it.isLoaded } }.readingCacheBytes)

        storage.onEvent(StorageEvent.ClearReadingCache)
        waiting { storage.state.first { it.message != null } }
        waiting { storage.state.first { it.readingCacheBytes == 0L && !it.isClearing } }

        assertTrue(!images.resolve("a.bin").exists(), "the cached files are gone")
        assertTrue(paths.cacheDirectory.exists(), "the cache folder stays")
    }

    @Test
    fun `the error log page shows what the app recorded`() {
        val log = holder<ErrorLogViewModel>()
        koin!!.get<ErrorLog>().record("A page failed to decode.", LogLevel.Warning)

        val state = waiting { log.state.first { s -> s.entries.any { it.message == "A page failed to decode." } } }

        assertEquals(LogLevel.Warning, state.entries.first { it.message == "A page failed to decode." }.level)
    }

    @Test
    fun `a backup is written to the snapshot folder and listed`() {
        val backup = holder<BackupViewModel>()
        waiting { backup.state.first { it.isLoaded } }

        backup.onEvent(BackupEvent.BackUpNow)

        val state = waiting { backup.state.first { it.snapshots.isNotEmpty() } }
        assertEquals(1, state.snapshots.size)
        assertTrue(state.snapshots.single().sizeBytes > 0)
        val folder = DesktopFolders.snapshots(paths)
        assertTrue(Files.list(folder).use { it.count() } == 1L, "the file is in the folder the Storage page counts")
    }

    private fun comic(
        file: Path,
        pages: Int,
    ) {
        ZipOutputStream(Files.newOutputStream(file)).use { zip ->
            repeat(pages) { index ->
                val image = BufferedImage(30, 40, BufferedImage.TYPE_INT_RGB)
                val bytes = ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
                zip.putNextEntry(ZipEntry("%03d.png".format(index + 1)))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    @Test
    fun `a comic file is imported as a title with a chapter and kept below the data folder`() {
        val source = root.resolve("Test Comic.cbz").also { comic(it, pages = 3) }
        val staged = root.resolve("staged/Test Comic.cbz").also { it.parent.createDirectories() }
        Files.copy(source, staged)
        val local = holder<LocalFilesViewModel>()
        waiting { local.state.first { it.isLoaded } }

        local.onEvent(LocalFilesEvent.FilesPicked(listOf(PickedPath("Test Comic.cbz", staged.toString()))))
        waiting { local.state.first { it.phase is ImportPhase.Choosing } }
        local.onEvent(LocalFilesEvent.ImportAsNew("Test Comic"))
        val finished = waiting { local.state.first { it.phase is ImportPhase.Finished } }

        val phase = finished.phase as ImportPhase.Finished
        assertEquals(1, phase.imported, phase.failure ?: phase.skipped.toString())
        val title = waiting { local.state.first { it.titles.isNotEmpty() } }.titles.single()
        assertEquals("Test Comic", title.title)
        assertEquals(1, title.chapterCount)
        assertTrue(Files.walk(DesktopFolders.imports(paths)).use { stream -> stream.anyMatch { Files.isRegularFile(it) } })
        assertTrue(!staged.exists(), "the importer deletes the copy it was given")
        assertTrue(source.exists(), "and never the original")
    }

    @Test
    fun `a library folder is added and its titles are found`() {
        val library = root.resolve("Library").also { it.createDirectories() }
        val series = library.resolve("Berserk").also { it.createDirectories() }
        comic(series.resolve("Berserk 01.cbz"), pages = 2)
        val folders = holder<LibraryFoldersViewModel>()
        assertTrue(waiting { folders.state.first { it.isLoaded } }.supported, "Windows can watch folders")

        folders.onEvent(
            LibraryFoldersEvent.Add(
                FolderPick("Library", FolderPickKind.Path, library.toString(), null, library.toString().lowercase(), library.toString()),
            ),
        )

        val row = waiting { folders.state.first { s -> s.folders.any { it.titles == 1 && it.scan == null } } }.folders.single()
        assertEquals(1, row.chapters)
    }

    private fun savedChapter(): ChapterRef {
        val chapter = ChapterRef(SeriesRef("alpha", "m1"), "c1")
        val store = koin!!.get<DownloadStore>()
        val files = koin!!.get<DownloadFiles>()
        runBlocking {
            store.enqueue(DownloadRecord(chapter, "Series", "Chapter 1", null, DownloadTrigger.Manual, queuedAtEpochMillis = 1))
            store.setPages(chapter, 2, scrambled = false)
            files.prepare(chapter)
            // One opaque page, and one with transparency that a PDF can only take as a picture on white.
            listOf(BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_INT_ARGB).forEachIndexed { index, type ->
                val bytes = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(60, 80, type), "png", it) }.toByteArray()
                Files.write(files.partFile(chapter, index).toNioPath(), bytes)
                files.commit(chapter, index)
            }
            store.complete(chapter, files.byteSize(chapter), 2)
        }
        return chapter
    }

    private fun artifact(format: ComicExportFormat): ExportedFile {
        val export = holder<ExportViewModel> { parametersOf(ExportTarget(SeriesRef("alpha", "m1"), "Series", null, isNovel = false)) }
        val choosing = waiting { export.state.first { it.phase == ExportPhase.Choosing } }
        assertEquals(listOf("c1"), choosing.choices.map { it.id })
        export.onEvent(ExportEvent.SelectFormat(format))
        export.onEvent(ExportEvent.Start)
        val done = waiting { export.state.first { it.phase == ExportPhase.Done || it.phase == ExportPhase.Failed } }
        assertEquals(ExportPhase.Done, done.phase, done.error.orEmpty())
        return done.files.single()
    }

    @Test
    fun `a downloaded chapter becomes a pdf with a page for each picture`() {
        savedChapter()

        val file = artifact(ComicExportFormat.Pdf)

        assertTrue(file.name.endsWith(".pdf"), file.name)
        org.apache.pdfbox.Loader
            .loadPDF(Path.of(file.path).toFile())
            .use { assertEquals(2, it.numberOfPages) }
    }

    @Test
    fun `a downloaded chapter becomes a zip of pictures`() {
        savedChapter()

        val file = artifact(ComicExportFormat.ImageZip)

        assertTrue(file.name.endsWith(".zip"), file.name)
        java.util.zip.ZipFile(Path.of(file.path).toFile()).use { zip ->
            assertEquals(2, zip.entries().asSequence().count { !it.isDirectory })
        }
    }

    @Test
    fun `the download service starts the engine and a chapter of a missing source fails with a reason`() {
        val notifier =
            object : Notifier {
                override fun showProgress(tooltip: String) = Unit

                override fun notify(
                    title: String,
                    body: String,
                    warning: Boolean,
                ) = Unit

                override fun clear() = Unit
            }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            DataServices(koin!!, paths, scope, notifier).startDownloads()
            val chapter = ChapterRef(SeriesRef("gone", "m1"), "c1")

            runBlocking { koin!!.get<DownloadEngine>().download(listOf(DownloadRequest(chapter, "Title", "Chapter 1"))) }

            val store = koin!!.get<DownloadStore>()
            val failed =
                waiting {
                    var found = store.failed()
                    while (found.isEmpty()) {
                        delay(100)
                        found = store.failed()
                    }
                    found
                }
            assertEquals(DownloadStatus.Failed, failed.single().status)
            assertTrue(
                failed
                    .single()
                    .errorMessage
                    .orEmpty()
                    .contains("no longer installed"),
                failed.single().errorMessage.orEmpty(),
            )
        } finally {
            scope.cancel()
        }
    }

    private companion object {
        const val DELETE_TRIES = 5
        const val DELETE_WAIT_MILLIS = 200L
    }
}
