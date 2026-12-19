package moe.boundless.kmp.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.shell.ShellEvent
import moe.boundless.kmp.browse.BrowseRoute
import moe.boundless.kmp.community.CommunityHomeRoute
import moe.boundless.kmp.history.HistoryRoute
import moe.boundless.kmp.library.LibraryRoute
import moe.boundless.kmp.reader.wiring.LocalOpenDriveBackup
import moe.boundless.kmp.reader.wiring.LocalOpenReadingSettings
import moe.boundless.kmp.reader.wiring.LocalOpenTextToSpeech
import moe.boundless.kmp.search.SearchRoute
import moe.boundless.kmp.security.ReadingHoursGate
import moe.boundless.kmp.settings.SettingsRoute
import moe.boundless.kmp.tabs.StatsRoute
import moe.boundless.kmp.tabs.UpcomingRoute
import moe.boundless.kmp.tabs.UpdatesRoute

/**
 * The tab in front, and only that tab (design 12.4): the others are out of composition, so they do no work. Each body sits in its
 * own saveable state, so its scroll position and the text in its fields survive a switch, a rotation and a fold; each route asks
 * for its state holder with `koinViewModel`, which scopes the holder to the entry of the tab scaffold, so a switch keeps a loaded
 * feed or the third page of the Library. [sidebarOpen] is true while the sidebar that slid over is open or opening: the Library
 * and History turn their own back handlers off then, so the first press closes only the sidebar.
 */
@Composable
internal fun TabBodies(
    selected: AppTab,
    sidebarOpen: Boolean,
    actions: TabsActions,
    onEvent: (ShellEvent) -> Unit,
) {
    val holder = rememberSaveableStateHolder()
    holder.SaveableStateProvider(selected.storedName) {
        when (selected) {
            AppTab.Library -> {
                LibraryRoute(
                    onOpenSeries = actions::openSeries,
                    onOpenChapter = actions::openChapter,
                    onOpenCategories = actions::openCategories,
                    onOpenMigration = actions::openMigration,
                    onOpenUpdates = actions::openLibraryUpdates,
                    onOpenMergeDuplicates = actions::openMergeDuplicates,
                    onOpenMissingSources = actions::openMissingSources,
                    onOpenBrowse = { onEvent(ShellEvent.SelectTab(AppTab.Browse)) },
                    onOpenLocalFiles = actions::openLocalFiles,
                    sidebarOpen = sidebarOpen,
                )
            }

            AppTab.Browse -> {
                ReadingHoursGate {
                    BrowseRoute(
                        onOpenSeries = actions::openSeries,
                        onOpenSources = actions::openSources,
                        onOpenGrid = actions::openCatalogueGrid,
                    )
                }
            }

            AppTab.Search -> {
                ReadingHoursGate {
                    SearchRoute(
                        onOpenSeries = actions::openSeries,
                        onOpenSource = actions::openSource,
                        onOpenSources = actions::openSources,
                    )
                }
            }

            AppTab.History -> {
                HistoryRoute(onOpenSeries = actions::openSeries, onOpenChapter = actions::openChapter, sidebarOpen = sidebarOpen)
            }

            AppTab.Updates -> {
                UpdatesRoute(onOpenSeries = actions::openSeries)
            }

            AppTab.Upcoming -> {
                UpcomingRoute(onOpenSeries = actions::openSeries, onOpenSettings = actions::openUpcomingSettings)
            }

            AppTab.Stats -> {
                StatsRoute(onOpenSeries = actions::openSeries, onOpenLeaderboard = actions::openLeaderboard)
            }

            AppTab.Community -> {
                CommunityHomeRoute(nav = rememberNav(actions), asTab = true)
            }

            AppTab.More -> {
                // The Reading row of the hub is drawn by SettingsScreen, which SettingsRoute does not hand a callback, so it comes by local.
                val openReading = remember(actions) { { actions.openReadingSettings(ReadingSettingsKind.Comics) } }
                val openDrive = remember(actions) { { actions.openDriveBackup() } }
                val openSpeech = remember(actions) { { actions.openTextToSpeech() } }
                CompositionLocalProvider(
                    LocalOpenReadingSettings provides openReading,
                    LocalOpenTextToSpeech provides openSpeech,
                    LocalOpenDriveBackup provides openDrive,
                ) {
                    SettingsRoute(
                        onOpen = actions::openSettings,
                        onOpenSearch = actions::openSettingsSearch,
                        onOpenContent = actions::openContentSettings,
                        onOpenSourcePreferences = actions::openSourcePreferences,
                        onOpenModeration = actions::openModeration,
                        onOpenLanguage = actions::openLanguage,
                        onOpenProfile = actions::openProfile,
                        onOpenCommunity = actions::openCommunity,
                    )
                }
            }
        }
    }
}
