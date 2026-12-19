package moe.boundless.data.local

import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.network.HttpTransport
import moe.boundless.data.local.folders.DefaultFolderScanner
import moe.boundless.data.local.folders.FolderBackend
import moe.boundless.data.local.folders.FolderScanner
import moe.boundless.data.local.folders.SqlWatchedFolders
import moe.boundless.data.local.folders.UnsupportedFolderScanner
import moe.boundless.data.local.folders.WatchedFolders
import moe.boundless.data.sources.runtime.BookResolver
import moe.boundless.data.sources.runtime.BuiltInSourcePart
import moe.boundless.data.sources.runtime.ServerAuth
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import kotlin.time.Clock

/**
 * Binds the imported titles over the one database, their files and the importer. Each platform binds a [LocalFilesRoot] below its
 * documents folder (listed after this module, so it wins); the default is a folder under the system temporary directory, which a test
 * graph can use as it is. A [PdfRasterizer] is optional.
 */
public val localDataModule: Module =
    module {
        single { LocalFilesRoot(okio.FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-local-files") }
        single<LocalLibrary> { SqlLocalLibrary(database = get(), dispatchers = get()) }
        single { LocalFiles(get<LocalFilesRoot>().path) }
        single { LocalCovers(okio.FileSystem.SYSTEM, get(), get(), getOrNull<PdfRasterizer>()) }
        single { LocalSourceClient(get(), get(), okio.FileSystem.SYSTEM, getOrNull<PdfRasterizer>(), getOrNull<ErrorLog>() ?: NoErrorLog) }
        single<LocalPack> { DefaultLocalPack(get(), get(), okio.FileSystem.SYSTEM) }
        // Each part has its own qualifier: two unqualified bindings of one type replace each other and the first is lost.
        single<BuiltInSourcePart>(named("local")) { LocalBuiltInSource(get(), get()) }
        single<LocalImporter> { get<DefaultLocalImporter>() }
        // A source's chapter that is a book file (EPUB, MOBI, PDF) is opened with the same readers; its files sit in the temporary folder.
        single<BookResolver> {
            DefaultBookResolver(
                fileSystem = okio.FileSystem.SYSTEM,
                transport = get<HttpTransport>(),
                servers = getOrNull<ServerAuth>() ?: ServerAuth.None,
                root = okio.FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-source-books",
                pdf = getOrNull<PdfRasterizer>(),
                clock = get<Clock>(),
                dispatchers = get(),
                errorLog = get(),
            )
        }
        single<ChapterImporter> { get<DefaultLocalImporter>() }
        single<WatchedFolders> { SqlWatchedFolders(database = get(), dispatchers = get(), clock = get<Clock>()) }
        // Watched folders need a platform backend; without one the scanner does nothing and the screens leave the section out.
        single<FolderScanner> {
            val backend = getOrNull<FolderBackend>()
            if (backend == null) {
                UnsupportedFolderScanner(get())
            } else {
                DefaultFolderScanner(
                    folders = get(),
                    library = get(),
                    importer = get(),
                    files = get(),
                    covers = get(),
                    backend = backend,
                    fileSystem = okio.FileSystem.SYSTEM,
                    clock = get<Clock>(),
                    dispatchers = get(),
                    errorLog = get(),
                    guardDir = get<LocalFilesRoot>().path.parent?.let { it / "folder_guard" },
                )
            }
        }
        single {
            DefaultLocalImporter(
                fileSystem = okio.FileSystem.SYSTEM,
                files = get(),
                library = get(),
                covers = get(),
                pdf = getOrNull<PdfRasterizer>(),
                rar = getOrNull<RarExtractor>(),
                clock = get<Clock>(),
                dispatchers = get(),
                errorLog = get(),
            )
        }
    }
