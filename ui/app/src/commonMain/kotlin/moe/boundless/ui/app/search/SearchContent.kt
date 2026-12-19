package moe.boundless.ui.app.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.feature.search.LibrarySuggestion
import moe.boundless.feature.search.SearchUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.search_pull_refresh
import moe.boundless.ui.app.resources.search_release_refresh
import moe.boundless.ui.mint.Entrances
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.PullToRefresh
import moe.boundless.ui.mint.rememberEntrances
import org.jetbrains.compose.resources.stringResource

private val RecentColumn = 400.dp
private val ColumnGap = 16.dp

/** The callbacks under the field and what a result's menu does. Built once, so the content skips when nothing it shows changed. */
@Stable
internal class SearchActions(
    val onUseRecent: (String) -> Unit,
    val onRemoveRecent: (String) -> Unit,
    val onClearRecent: () -> Unit,
    val onCard: (SearchGridItem.Card) -> Unit,
    val onHeader: (SearchGridItem.Header) -> Unit,
    val onSuggestion: (LibrarySuggestion) -> Unit,
    val onButton: (ButtonKind) -> Unit,
    /** The reader pulled the results down, or pressed Retry on the notice of the sources that failed. */
    val onRefresh: () -> Unit,
    /** Cancel on the wait: the field is cleared, which drops the search. */
    val onCancel: () -> Unit,
    val onOpenSource: (String) -> Unit,
    val library: SearchLibraryActions?,
    val kind: SearchContentKind,
)

/** How the content is laid out and what the platform allows: the sizes, and whether there is touch. */
@Immutable
internal class SearchLook(
    /** Whether the window has room for the list of sources beside the results, and the Recent panel beside the invitation. */
    val wide: Boolean,
    /** The width of the window in dp, which decides how large a cover is. */
    val windowDp: Double,
    /** The height the bar at the foot of the app takes, which the last row must clear. */
    val bottomInset: Dp,
    val animate: Boolean,
    val pullToRefresh: Boolean,
    val closeKeyboardOnScroll: Boolean,
)

/**
 * Everything under the field, as [layout] arranges it: the Recent panel, the suggestions, the notices above results and the body.
 * With saved searches and nothing typed the panel is the whole tab, and in a wide window it sits beside the invitation.
 */
@Composable
internal fun SearchContent(
    state: SearchUiState,
    layout: SearchLayout,
    names: List<String>,
    actions: SearchActions,
    look: SearchLook,
    grids: SearchGrids,
    icons: Map<String, ImageRef>,
    modifier: Modifier = Modifier,
) {
    val entrances = rememberEntrances()
    if (layout.recent == RecentPlace.Fills) {
        if (look.wide) {
            Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(ColumnGap)) {
                RecentPanel(
                    state.recent,
                    actions.onUseRecent,
                    actions.onRemoveRecent,
                    actions.onClearRecent,
                    Modifier.width(RecentColumn).fillMaxHeight(),
                    look.bottomInset,
                    entrances,
                    look.animate,
                )
                Box(Modifier.weight(1f).fillMaxHeight()) { BodyContent(state, layout, names, actions, look, grids, icons, entrances) }
            }
        } else {
            RecentPanel(
                state.recent,
                actions.onUseRecent,
                actions.onRemoveRecent,
                actions.onClearRecent,
                modifier.fillMaxSize(),
                look.bottomInset,
                entrances,
                look.animate,
            )
        }
        return
    }
    Column(modifier.fillMaxSize()) {
        if (layout.recent == RecentPlace.Capped) {
            RecentPanel(
                state.recent,
                actions.onUseRecent,
                actions.onRemoveRecent,
                actions.onClearRecent,
                Modifier.heightIn(max = PanelMaxHeight),
                entrances = entrances,
                animate = look.animate,
            )
        }
        if (layout.suggestions == SuggestionsPlace.Above) {
            SuggestionsPanel(
                state.librarySuggestions,
                actions.onSuggestion,
                Modifier
                    .heightIn(max = PanelMaxHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MintMetrics.Gutter, vertical = 4.dp),
            )
        }
        Box(Modifier.weight(1f)) { BodyContent(state, layout, names, actions, look, grids, icons, entrances) }
    }
}

@Composable
private fun BodyContent(
    state: SearchUiState,
    layout: SearchLayout,
    names: List<String>,
    actions: SearchActions,
    look: SearchLook,
    grids: SearchGrids,
    icons: Map<String, ImageRef>,
    entrances: Entrances,
) {
    when (val body = layout.body) {
        is SearchBody.Message -> {
            val spec = remember(body.reason, names, state.failures) { StateRules.of(body.reason, names, state.failures) }
            MessageState(spec, actions.onButton, entrances = entrances, animate = look.animate)
        }

        is SearchBody.Searching -> {
            SearchingState(LabelRules.searching(body.names).text(), look.animate, actions.onCancel)
        }

        SearchBody.Invitation -> {
            InvitationState(remember(names) { StateRules.invitation(names) }, entrances = entrances, animate = look.animate)
        }

        SearchBody.Results -> {
            ResultsPane(state, layout.suggestions == SuggestionsPlace.InGrid, actions, look, grids, icons, entrances)
        }
    }
}

/** The results: the notices above them, the grid of every source's block and, in a wide window, the list of sources beside them. */
@Composable
private fun ResultsPane(
    state: SearchUiState,
    suggestionsInGrid: Boolean,
    actions: SearchActions,
    look: SearchLook,
    grids: SearchGrids,
    icons: Map<String, ImageRef>,
    entrances: Entrances,
) {
    val items =
        remember(state.sections, state.librarySuggestions, suggestionsInGrid) {
            GridItems.of(state.sections, if (suggestionsInGrid) state.librarySuggestions else emptyList())
        }
    val grid = grids.grid(state.searchedQuery)
    val rows = remember(state.sections, state.failures, state.pendingSourceNames, state.options.sources) { RailRules.rowsOf(state) }
    val scope = rememberCoroutineScope()
    val animate = look.animate
    val onJump: (String) -> Unit =
        remember(items, grid, scope, animate) {
            { sourceId ->
                val index = GridItems.headerIndex(items, sourceId)
                if (index >= 0) scope.launch { if (animate) grid.animateScrollToItem(index) else grid.scrollToItem(index) }
            }
        }
    if (look.closeKeyboardOnScroll) CloseKeyboardOnScroll(grid)
    Row(Modifier.fillMaxSize()) {
        if (look.wide && rows.isNotEmpty()) SearchRail(rows, icons, onJump, actions.onOpenSource, look.bottomInset)
        Column(Modifier.weight(1f).fillMaxHeight()) {
            ResultNotices(state, actions)
            // The holder clears the results the moment it asks again, so the Searching state is the feedback and the pull has none.
            PullToRefresh(
                refreshing = false,
                onRefresh = actions.onRefresh,
                enabled = look.pullToRefresh,
                animate = animate,
                pullWords = stringResource(Res.string.search_pull_refresh),
                releaseWords = stringResource(Res.string.search_release_refresh),
                modifier = Modifier.weight(1f).testTag(SearchTags.PULL),
            ) {
                ResultsGrid(items, grid, state.marks, actions, look.windowDp, look.bottomInset, entrances = entrances, animate = animate)
            }
        }
    }
}

/** The notices above results: sources still out, and sources that failed while the rest answered. */
@Composable
private fun ResultNotices(
    state: SearchUiState,
    actions: SearchActions,
) {
    val pending = state.pendingSourceNames
    if (pending.isNotEmpty()) {
        val total = maxOf(state.askedSources, pending.size)
        val answered = total - pending.size
        StillSearchingNotice(LabelRules.progress(answered, total).text(), answered.toFloat() / total)
    }
    val failures = state.failures
    if (failures.isNotEmpty()) {
        FailureNotice(LabelRules.failureNotice(failures.map { it.sourceName }).text(), actions.onRefresh)
    }
}

/** Scrolling the results puts the keyboard away. */
@Composable
private fun CloseKeyboardOnScroll(grid: LazyGridState) {
    val focusManager = LocalFocusManager.current
    LaunchedEffect(grid, focusManager) {
        snapshotFlow { grid.isScrollInProgress }.filter { it }.collect { focusManager.clearFocus() }
    }
}
