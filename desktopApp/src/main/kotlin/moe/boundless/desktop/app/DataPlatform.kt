package moe.boundless.desktop.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.runDetached
import moe.boundless.core.preferences.ReadingCachePreferences
import moe.boundless.data.backup.container.BackupCipher
import moe.boundless.data.backup.container.JcaBackupCipher
import moe.boundless.data.downloads.DownloadNetwork
import moe.boundless.data.downloads.export.EpubImageTranscoder
import moe.boundless.data.local.LocalFilesRoot
import moe.boundless.data.local.PdfRasterizer
import moe.boundless.data.local.folders.FolderBackend
import moe.boundless.data.local.folders.FolderScanner
import moe.boundless.data.sources.catalog.CatalogCrawler
import moe.boundless.desktop.downloads.DesktopDownloadService
import moe.boundless.desktop.downloads.SkiaImageTranscoder
import moe.boundless.desktop.local.PdfBoxRasterizer
import moe.boundless.desktop.platform.AssumingOnlineDownloadNetwork
import moe.boundless.desktop.platform.DesktopDownloadNetwork
import moe.boundless.desktop.platform.DesktopFolderBackend
import moe.boundless.desktop.platform.DesktopFolders
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.platform.DesktopStorageProbe
import moe.boundless.desktop.platform.Folders
import moe.boundless.desktop.platform.Notifier
import moe.boundless.desktop.platform.TrayAction
import moe.boundless.desktop.platform.TrayNotifier
import moe.boundless.desktop.platform.WindowFocus
import moe.boundless.desktop.ui.downloads.DownloadsText
import moe.boundless.feature.backup.BackupDirectories
import moe.boundless.feature.backup.BackupTempFiles
import moe.boundless.feature.backup.auto.AutoBackupRunner
import moe.boundless.feature.downloads.engine.DownloadEngine
import moe.boundless.feature.settings.storage.StorageProbe
import moe.boundless.feature.shell.AppLinkRequests
import okio.Path.Companion.toPath
import org.koin.core.Koin
import org.koin.core.module.Module
import org.koin.dsl.module
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The platform edges of the data pages on Windows: where imported titles live, how a PDF is drawn and a watched folder is read, what
 * the Storage page measures, the cipher and the folders of a backup, and the picture codec an EPUB or a PDF artifact needs. Listed
 * last in the graph, so each replaces the quiet default of the module that comes before it.
 */
internal fun dataPlatformModule(paths: DesktopPaths): Module =
    module {
        single { LocalFilesRoot(DesktopFolders.imports(paths).toString().toPath()) }
        single<PdfRasterizer> { PdfBoxRasterizer() }
        single<FolderBackend> { DesktopFolderBackend() }
        single<StorageProbe> { DesktopStorageProbe(paths) }
        single<BackupCipher> { JcaBackupCipher() }
        single {
            BackupDirectories(
                cache =
                    DesktopFolders
                        .scratch(paths)
                        .resolve("backup")
                        .toString()
                        .toPath(),
                snapshots = DesktopFolders.snapshots(paths).toString().toPath(),
            )
        }
        single<EpubImageTranscoder> { SkiaImageTranscoder() }
        single<DownloadNetwork> { AssumingOnlineDownloadNetwork(DesktopDownloadNetwork(), get()) }
    }

/**
 * Starts what runs for the whole life of the window and belongs to the data pages: the download engine and its notice in the
 * notification area, the scan of the library folders, the automatic backups, and the limit of the reading cache.
 */
internal class DataServices(
    private val koin: Koin,
    private val paths: DesktopPaths,
    private val scope: CoroutineScope,
    private val notifier: Notifier? = null,
) {
    /** Starts every service. Call once, after the graph is up. */
    fun start() {
        startDownloads()
        koin.get<FolderScanner>().start()
        // The merged catalogue is built in the background while the window is in front.
        koin.get<CatalogCrawler>().start()
        scope.launch { keepBackups() }
        scope.launch { keepCacheWithinLimit() }
        scope.launch(Dispatchers.IO) { BackupTempFiles.sweep(koin.get()) }
    }

    /** Starts the download engine and its notice in the notification area. */
    fun startDownloads() {
        val links = koin.get<AppLinkRequests>()
        val open: () -> Unit = {
            links.offer("boundless://downloads")
            WindowFocus.bringToFront()
        }
        lateinit var downloads: DesktopDownloadService
        val tray =
            notifier
                ?: TrayNotifier(
                    onOpen = open,
                    actions =
                        listOf(
                            TrayAction("Open Downloads", open),
                            TrayAction(DownloadsText.NOTIFICATION_PAUSE) { downloads.pauseAll() },
                            TrayAction("Open Inkstone") { WindowFocus.bringToFront() },
                        ),
                )
        downloads = DesktopDownloadService(koin.get<DownloadEngine>(), koin.get(), tray, scope)
        downloads.start()
    }

    // The automatic backup: a check shortly after launch, then every quarter of an hour while the app runs. The runner decides
    // whether one is due, so a check that finds nothing due costs a read of the settings.
    private suspend fun keepBackups() {
        delay(BACKUP_LAUNCH_DELAY)
        val runner = koin.get<AutoBackupRunner>()
        val log = koin.get<ErrorLog>()
        while (true) {
            runDetached(onFailure = { log.record("The automatic backup check failed: ${it.message}", LogLevel.Warning) }) {
                runner.runIfDue()
            }
            delay(BACKUP_CHECK_EVERY)
        }
    }

    // The Reading Cache limit of the Storage page holds the cache folder: at launch and whenever the limit changes, the oldest files
    // go until it is within the limit.
    private suspend fun keepCacheWithinLimit() {
        koin.get<ReadingCachePreferences>().limit.collectLatest { limit ->
            val bytes = limit.bytes ?: return@collectLatest
            withContext(Dispatchers.IO) { Folders.trimTo(paths.cacheDirectory, bytes) }
        }
    }

    private companion object {
        val BACKUP_LAUNCH_DELAY: Duration = 15.seconds
        val BACKUP_CHECK_EVERY: Duration = 15.minutes
    }
}
