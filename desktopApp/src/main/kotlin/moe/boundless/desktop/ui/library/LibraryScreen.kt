package moe.boundless.desktop.ui.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.SeriesRef
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.common.AssignCategoriesDialog
import moe.boundless.desktop.ui.common.MigrationTargetDialog
import moe.boundless.desktop.ui.common.migrationKeys
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.library.LibraryDestination
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryViewModel
import moe.boundless.ui.app.library.LibraryScreen as MintLibraryScreen

private val TOP_ROOM = 28.dp
private val BOTTOM_ROOM = 16.dp

/**
 * The Library tab: the shared Mint screen, with the window around it. The keyboard moves over the covers, a right click opens a menu
 * on a title, Ctrl+F opens the search and F5 looks for new episodes. The category and migration questions and the pages a title or
 * the menu opens are the window's. The place in the list is kept for as long as the window lives, so a tab that is left and opened
 * again finds it.
 */
@Composable
internal fun LibraryScreen(
    grid: LazyGridState,
    onOpenBrowse: (() -> Unit)?,
    modifier: Modifier = Modifier,
    list: LazyListState = rememberLazyListState(),
) {
    val holder = rememberHolder<LibraryViewModel>()
    val state by holder.state.collectAsState()
    val pages = LocalNavigator.current
    val send = remember(holder) { { event: LibraryEvent -> holder.onEvent(event) } }

    DisposableEffect(holder) {
        holder.onEvent(LibraryEvent.ScreenStarted)
        onDispose { holder.onEvent(LibraryEvent.ScreenStopped) }
    }
    var assigning by remember { mutableStateOf<List<SeriesRef>?>(null) }
    var migrating by remember { mutableStateOf<LibraryDestination.Migrate?>(null) }
    // The title a right click picked for Edit Details stays picked behind the sheet; closing it puts the selection away.
    val detailsOpen = state.details != null
    var detailsWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(detailsOpen) {
        if (detailsWasOpen && !detailsOpen) send(LibraryEvent.ClearSelection)
        detailsWasOpen = detailsOpen
    }
    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            is LibraryDestination.AssignCategories -> {
                assigning = destination.series
            }

            is LibraryDestination.Migrate -> {
                migrating = destination
            }

            else -> {
                destination.toRoute()?.let(pages::push)
            }
        }
        send(LibraryEvent.NavHandled(request.id))
    }
    val shortcuts = LocalShortcuts.current
    var find by remember { mutableIntStateOf(0) }
    LaunchedEffect(shortcuts) {
        shortcuts.events.collect {
            when (it) {
                Shortcut.Find -> if (pages.top == null) find++
                Shortcut.Refresh -> if (pages.top == null) send(LibraryEvent.CheckForUpdates)
                else -> Unit
            }
        }
    }

    MintHost {
        MintLibraryScreen(
            state = state,
            onEvent = send,
            onOpenBrowse = onOpenBrowse,
            onOpenLocalFiles = { pages.push(Route.LocalFiles) },
            modifier = modifier,
            contentPadding = PaddingValues(top = TOP_ROOM, bottom = BOTTOM_ROOM),
            pullToRefresh = false,
            animate = !LocalReduceMotion.current,
            keyboard = true,
            findRequest = find,
            gridState = grid,
            listState = list,
        )
    }
    assigning?.let { titles -> AssignCategoriesDialog(titles) { assigning = null } }
    migrating?.let { asked ->
        MigrationTargetDialog(
            asked.series,
            onPick = { targetId ->
                migrating = null
                pages.push(Route.Migration(migrationKeys(asked.series), targetId, asked.matchTarget))
            },
            onDismiss = { migrating = null },
        )
    }
}

/** The page a destination opens, or null when it opens a dialog over the Library instead. */
internal fun LibraryDestination.toRoute(): Route? =
    when (this) {
        is LibraryDestination.OpenSeries -> Route.Series(series.sourceId, series.mangaId)
        is LibraryDestination.OpenChapter -> Route.Reader(chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId)
        LibraryDestination.ManageCategories -> Route.Categories
        LibraryDestination.OpenUpdateSettings -> Route.LibraryUpdates
        LibraryDestination.FindMissingSources -> Route.MissingSources
        LibraryDestination.MergeDuplicates -> Route.MergeDuplicates
        else -> null
    }
