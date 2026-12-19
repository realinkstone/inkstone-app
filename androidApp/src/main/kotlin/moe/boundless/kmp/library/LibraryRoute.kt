package moe.boundless.kmp.library

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.libraryKey
import moe.boundless.feature.library.LibraryDestination
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryViewModel
import moe.boundless.kmp.library.assign.AssignCategoriesSheet
import moe.boundless.kmp.library.assign.SeriesRefSaver
import moe.boundless.kmp.library.migration.MigrationTargetSheet
import moe.boundless.kmp.navigation.clearingTabBar
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.components.NavRequestEffect
import moe.boundless.ui.app.library.LibraryScreen
import org.koin.compose.viewmodel.koinViewModel

/**
 * The Library tab: connects the shared [LibraryViewModel] to the Mint [LibraryScreen] every platform shares. Opening a title or a
 * chapter, Manage Categories, the Library Updates page and the Browse tab are the shell's to perform, so the screen asks through the
 * callbacks and then acknowledges the request. The assignment and migration sheets are drawn here, over the tab.
 *
 * [sidebarOpen] is true while the summoned sidebar is open or opening. The screen's own back handling (clear the selection, then close
 * the search field) is off then, so the first press closes the sidebar and the next one reaches the Library (design section 12.6).
 */
@Composable
fun LibraryRoute(
    onOpenSeries: (SeriesRef) -> Unit,
    onOpenChapter: (ChapterRef) -> Unit,
    onOpenCategories: () -> Unit,
    onOpenMigration: (titleKeys: List<String>, targetId: String, matchTarget: Boolean) -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenMergeDuplicates: () -> Unit,
    onOpenMissingSources: () -> Unit,
    onOpenBrowse: () -> Unit,
    onOpenLocalFiles: () -> Unit,
    sidebarOpen: Boolean = false,
) {
    val viewModel = koinViewModel<LibraryViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (LibraryEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    LibraryVisibilityEffect(onEvent)
    var assignTitles by rememberSaveable(stateSaver = SeriesRefSaver) { mutableStateOf(emptyList<SeriesRef>()) }
    var migrateTitles by rememberSaveable(stateSaver = SeriesRefSaver) { mutableStateOf(emptyList<SeriesRef>()) }
    var migrateMatching by rememberSaveable { mutableStateOf(false) }
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { id -> onEvent(LibraryEvent.NavHandled(id)) },
        perform = { destination ->
            when (destination) {
                is LibraryDestination.OpenSeries -> {
                    onOpenSeries(destination.series)
                }

                is LibraryDestination.OpenChapter -> {
                    onOpenChapter(destination.chapter)
                }

                is LibraryDestination.AssignCategories -> {
                    assignTitles = destination.series
                }

                is LibraryDestination.Migrate -> {
                    migrateMatching = destination.matchTarget
                    migrateTitles = destination.series
                }

                LibraryDestination.ManageCategories -> {
                    onOpenCategories()
                }

                LibraryDestination.OpenUpdateSettings -> {
                    onOpenUpdates()
                }

                LibraryDestination.FindMissingSources -> {
                    onOpenMissingSources()
                }

                LibraryDestination.MergeDuplicates -> {
                    onOpenMergeDuplicates()
                }
            }
        },
    )
    MintHost {
        LibraryScreen(
            state = state,
            onEvent = onEvent,
            onOpenBrowse = onOpenBrowse,
            onOpenLocalFiles = onOpenLocalFiles,
            backEnabled = !sidebarOpen,
            contentPadding = WindowInsets.safeDrawing.asPaddingValues().clearingTabBar(),
            animate = !rememberReduceMotion(),
        )
    }
    if (assignTitles.isNotEmpty()) {
        AssignCategoriesSheet(series = assignTitles, onDismiss = { assignTitles = emptyList() })
    }
    if (migrateTitles.isNotEmpty()) {
        MigrationTargetSheet(
            titles = migrateTitles,
            onPick = { targetId ->
                val keys = migrateTitles.map { libraryKey(it) }
                migrateTitles = emptyList()
                onOpenMigration(keys, targetId, migrateMatching)
            },
            onDismiss = { migrateTitles = emptyList() },
        )
    }
}
