package moe.boundless.feature.library

import moe.boundless.data.downloads.DownloadQueue
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.feature.library.update.DefaultLibraryUpdateRunner
import moe.boundless.feature.library.update.DownloadNewChapters
import moe.boundless.feature.library.update.NoNewChapterSink
import moe.boundless.feature.library.update.UpdateLimits
import moe.boundless.feature.library.update.UpdateServices
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The Koin property that sets how many titles an update check keeps in flight across all sources, written as text: `"6"`.
 * Absent, it is four, the figure for a phone or a tablet; the Mac app sets it to six (ADR 0014). A value that is not a number
 * reads as the default, because a check must never fail to start over its tuning.
 */
public const val LIBRARY_UPDATE_LANES_PROPERTY: String = "libraryUpdate.globalLanes"

/**
 * Binds `LibraryUpdateRunner` to the implementation in `update/`, one for the whole app, and gives the Library Updates page its
 * state holder. The runner needs the library, the sources, the content rules, the preferences and the status store of their
 * modules, and the tracer, error log, clock and dispatchers of the common ones.
 */
internal val libraryUpdateModule: Module =
    module {
        single<LibraryUpdateRunner> {
            val lanes = getProperty(LIBRARY_UPDATE_LANES_PROPERTY, "").toIntOrNull() ?: UpdateLimits.DEFAULT_GLOBAL
            DefaultLibraryUpdateRunner(
                UpdateServices(
                    library = get(),
                    categories = get(),
                    installed = get(),
                    runtime = get(),
                    lanes = get(),
                    preferences = get(),
                    content = get(),
                    libraryContent = get(),
                    statusStore = get(),
                    newChapters = getOrNull<DownloadQueue>()?.let { DownloadNewChapters(it, get(), get(), get()) } ?: NoNewChapterSink,
                    tracer = get(),
                    errorLog = get(),
                    clock = get(),
                    dispatchers = get(),
                    limits = UpdateLimits(global = lanes),
                ),
            )
        }
        factory { LibraryUpdatesViewModel(get(), get(), get(), get()) }
    }
