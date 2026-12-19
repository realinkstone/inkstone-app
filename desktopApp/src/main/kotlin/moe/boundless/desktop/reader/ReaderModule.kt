package moe.boundless.desktop.reader

import moe.boundless.core.model.ReadingCacheLimit
import moe.boundless.core.preferences.ReadingCachePreferences
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.feature.reader.platform.PageWarmer
import moe.boundless.feature.reader.platform.ReaderDevice
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The Windows half of the reader's seams. It is listed after the reader's own module, so the page warmer and the device here replace
 * the quiet defaults there. [ReaderPageFiles] is the one cache of page bytes: the warmer fills it and the comic renderer reads it.
 */
internal fun readerPlatformModule(paths: DesktopPaths): Module =
    module {
        single {
            val limits = get<ReadingCachePreferences>()
            ReaderPageFiles(
                resolver = get(),
                gateway = get(),
                directory = paths.cacheDirectory.resolve("reader_pages"),
                limitBytes = { limits.current().bytes ?: ReadingCacheLimit.UNLIMITED_CAP_BYTES },
            )
        }
        single<PageWarmer> { DesktopPageWarmer(get()) }
        single<ReaderDevice> { WindowsReaderDevice }
    }
