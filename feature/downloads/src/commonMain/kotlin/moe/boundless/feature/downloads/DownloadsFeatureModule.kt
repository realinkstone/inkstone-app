package moe.boundless.feature.downloads

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.data.downloads.DownloadQueue
import moe.boundless.data.downloads.DownloadsLocation
import moe.boundless.data.downloads.NoRetryScheduler
import moe.boundless.data.downloads.RetryScheduler
import moe.boundless.data.local.LocalFilesRoot
import moe.boundless.feature.downloads.engine.DownloadEngine
import moe.boundless.feature.downloads.export.ExportService
import moe.boundless.feature.downloads.export.ExportViewModel
import moe.boundless.feature.downloads.folder.DownloadsFolderViewModel
import moe.boundless.feature.downloads.screen.DownloadQueueViewModel
import moe.boundless.feature.downloads.screen.DownloadsViewModel
import okio.FileSystem
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Binds the download engine, the [DownloadQueue] the other features ask it through and the two screen state holders. A platform
 * module binds the seams this one needs: a `DownloadsRoot` and a `PageFetcher` (and a `DownloadNetwork` when it can tell cellular from
 * Wi-Fi). A platform that can wake the app for a retry binds a `RetryScheduler`, and the root starts the engine with
 * `DownloadEngine.start()` once the graph is up.
 */
@OptIn(ExperimentalCoroutinesApi::class)
public val downloadsFeatureModule: Module =
    module {
        single {
            val dispatchers: DispatcherProvider = get()
            // One thread: the engine keeps its state in plain fields and relies on it.
            DownloadEngine(
                store = get(),
                files = get(),
                preferences = get(),
                runtime = get(),
                installed = get(),
                resolver = get(),
                fetcher = get(),
                descrambler = get(),
                network = get(),
                errorLog = get(),
                clock = get(),
                dispatchers = dispatchers,
                scope = CoroutineScope(SupervisorJob() + dispatchers.default.limitedParallelism(1)),
                retryScheduler = getOrNull<RetryScheduler>() ?: NoRetryScheduler,
            )
        }
        single<DownloadQueue> { get<DownloadEngine>() }
        factory {
            DownloadsViewModel(
                store = get(),
                engine = get(),
                preferences = get(),
                library = get(),
                pages = get(),
                dispatchers = get(),
            )
        }
        factory { DownloadQueueViewModel(store = get(), engine = get(), preferences = get(), dispatchers = get()) }
        factory { DownloadsFolderViewModel(location = get(), relocator = get(), engine = get(), store = get(), dispatchers = get()) }
        single {
            ExportService(
                store = get(),
                downloaded = get(),
                runtime = get(),
                installed = get(),
                library = get(),
                customCovers = get(),
                readerPreferences = get(),
                resolver = get(),
                fetcher = get(),
                writer = get(),
                errorLog = get(),
                dispatchers = get(),
                localCoverRoots = {
                    withContext(get<DispatcherProvider>().io) {
                        listOfNotNull(
                            get<DownloadsLocation>().current(),
                            getOrNull<LocalFilesRoot>()?.path,
                            FileSystem.SYSTEM_TEMPORARY_DIRECTORY,
                        )
                    }
                },
            )
        }
        factory { params ->
            ExportViewModel(target = params.get(), service = get(), preferences = get(), errorLog = get(), dispatchers = get())
        }
    }
