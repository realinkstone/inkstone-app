package moe.boundless.feature.library

import kotlinx.coroutines.flow.first
import moe.boundless.core.preferences.ChapterBookmarks
import moe.boundless.data.library.BookmarkedTitles
import moe.boundless.feature.library.background.BackgroundViewModel
import moe.boundless.feature.library.background.LibraryArtwork
import moe.boundless.feature.library.duplicates.MergeDuplicatesViewModel
import moe.boundless.feature.library.migration.MigrationSetupViewModel
import moe.boundless.feature.library.migration.MigrationViewModel
import moe.boundless.feature.library.missing.MissingSourcesViewModel
import moe.boundless.feature.library.tabs.StatsViewModel
import moe.boundless.feature.library.tabs.UpcomingSettingsViewModel
import moe.boundless.feature.library.tabs.UpcomingViewModel
import moe.boundless.feature.library.tabs.UpdatesViewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The Library tab, Manage Categories and the assignment sheet. `CategoryAssignViewModel` takes the titles it files as its one
 * parameter: `parametersOf(listOfSeriesRefs)`.
 */
internal val libraryScreensModule: Module =
    module {
        factory {
            LibraryViewModel(
                library = get(),
                pages = get(),
                categories = get(),
                history = get(),
                readMarks = get(),
                preferences = get(),
                libraryContent = get(),
                content = get(),
                installed = get(),
                runtime = get(),
                updateRunner = get(),
                tracer = get(),
                dispatchers = get(),
                clock = get(),
                downloadStore = getOrNull(),
                stars = getOrNull(),
                titleOverrides = getOrNull(),
                customCovers = getOrNull(),
                network = getOrNull(),
            )
        }
        // The library asks the preferences which titles have a starred chapter for its Bookmarked filter.
        single<BookmarkedTitles> {
            val stars: ChapterBookmarks = get()
            BookmarkedTitles { stars.stars.first().titles() }
        }
        factory { BackgroundViewModel(preferences = get(), artwork = LibraryArtwork(pages = get(), access = get())) }
        factory { CategoriesViewModel(categories = get(), preferences = get(), dispatchers = get()) }
        factory {
            UpdatesViewModel(
                pages = get(),
                runner = get(),
                statusStore = get(),
                content = get(),
                libraryContent = get(),
                installed = get(),
                dispatchers = get(),
                clock = get(),
                feed = getOrNull(),
                library = getOrNull(),
            )
        }
        factory {
            UpcomingViewModel(
                releases = get(),
                preferences = get(),
                pages = get(),
                content = get(),
                libraryContent = get(),
                installed = get(),
                dispatchers = get(),
                clock = get(),
            )
        }
        factory {
            StatsViewModel(
                history = get(),
                library = get(),
                content = get(),
                libraryContent = get(),
                installed = get(),
                streaks = get(),
                dispatchers = get(),
                clock = get(),
                statistics = getOrNull(),
            )
        }
        factory { UpcomingSettingsViewModel(preferences = get(), categories = get(), pages = get()) }
        factory {
            MissingSourcesViewModel(
                pages = get(),
                installed = get(),
                repos = get(),
                catalog = get(),
                installer = get(),
                dispatchers = get(),
            )
        }
        factory { MergeDuplicatesViewModel(merger = get(), pages = get(), installed = get(), dispatchers = get()) }
        factory { params -> CategoryAssignViewModel(titles = params.get(), categories = get(), dispatchers = get()) }
        // `parametersOf(titleKeys, targetSourceId, matchTarget)`: the library keys of the titles to move, the source to move them to, and
        // whether to narrow them to the ones that source plainly replaces.
        factory { params ->
            MigrationViewModel(
                titleKeys = params.get(0),
                targetId = params.get(1),
                runtime = get(),
                migration = get(),
                pages = get(),
                installed = get(),
                preferences = get(),
                errorLog = get(),
                dispatchers = get(),
                matchTarget = params.getOrNull() ?: false,
                covers = getOrNull(),
            )
        }
        // `parametersOf(titleKeys)`.
        factory { params ->
            MigrationSetupViewModel(titleKeys = params.get(0), pages = get(), installed = get(), preferences = get(), dispatchers = get())
        }
    }
