package moe.boundless.data.downloads

import moe.boundless.data.downloads.export.BookPlatform
import moe.boundless.data.downloads.export.EpubImageTranscoder
import moe.boundless.data.downloads.export.ExportWriter
import moe.boundless.data.downloads.export.NoBookPlatform
import moe.boundless.data.downloads.export.NoEpubImageTranscoder
import okio.FileSystem
import okio.Path
import org.koin.core.module.Module
import org.koin.dsl.module

/** Where saved chapters live: the platform binds one below its documents folder. */
public data class DownloadsRoot(
    val path: Path,
)

/** Binds the download store over the one database, the files and the reader's view of them, and the export writer. Needs a [DownloadsRoot]; a platform binds an [EpubImageTranscoder] to let WebP pages into an EPUB. */
public val downloadsDataModule: Module =
    module {
        single { DownloadsRelocator() }
        single<DownloadStore> { SqlDownloadStore(database = get(), dispatchers = get(), errorLog = get()) }
        single {
            val default = get<DownloadsRoot>().path
            // The pointer sits beside the default folder, in the same app data, and belongs to this device alone.
            DownloadsLocation(pointer = (default.parent ?: default) / "downloads-location.txt", defaultPath = default)
        }
        single<DownloadFiles> { OkioDownloadFiles(rootOf = { get<DownloadsLocation>().current() }) }
        single<DownloadNetwork> { UnknownDownloadNetwork }
        single<DownloadedChapters> { StoreDownloadedChapters(store = get(), files = get(), dispatchers = get()) }
        single {
            ExportWriter(
                FileSystem.SYSTEM,
                getOrNull<EpubImageTranscoder>() ?: NoEpubImageTranscoder,
                get(),
                getOrNull<BookPlatform>() ?: NoBookPlatform,
            )
        }
    }
