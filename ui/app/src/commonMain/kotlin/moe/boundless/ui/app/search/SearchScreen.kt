package moe.boundless.ui.app.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.images.ImageRef
import moe.boundless.feature.search.SearchEvent
import moe.boundless.feature.search.SearchPhase
import moe.boundless.feature.search.SearchUiState
import moe.boundless.ui.app.LocalBackHandler
import moe.boundless.ui.app.library.MessageToast
import moe.boundless.ui.mint.MintColors

/**
 * The Search tab in the Mint look, the same on every platform: a field over the sources, then what comes back from each in one grid
 * under a header per source, or the saved searches, a full screen state, or the wait. It shows [state] and sends [onEvent]; opening a
 * title, a source and the Sources page is the host's, answered from the state's navigation request. The text of the field and whether
 * the options sheet is open are the view's.
 *
 * [contentPadding] carries the insets: its top clears the status bar, its bottom the bar at the foot of the app. [animate] turns the
 * motion off for tests and for reduced motion. [pullToRefresh] and [closeKeyboardOnScroll] are for touch; [autofocus] puts the cursor in
 * the field when the tab opens, and [active] is false while a page covers the tab. A rise of [findRequest] puts it there too. [grids]
 * keeps the place in the results of each recent search, so a tab that is left and opened again finds them where they were. [icons] are
 * the sources' icons by id, for the list beside the results of a source that has no block yet. [library] gives the menu of a result its
 * Add to library and Remove from library.
 */
@Composable
public fun SearchScreen(
    state: SearchUiState,
    onEvent: (SearchEvent) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    pullToRefresh: Boolean = true,
    closeKeyboardOnScroll: Boolean = true,
    autofocus: Boolean = false,
    active: Boolean = true,
    findRequest: Int = 0,
    grids: SearchGrids = remember { SearchGrids() },
    icons: Map<String, ImageRef> = emptyMap(),
    library: SearchLibraryActions? = null,
) {
    var text by rememberSaveable { mutableStateOf(state.query) }
    var taken by rememberSaveable { mutableStateOf(state.asked) }
    var optionsOpen by rememberSaveable { mutableStateOf(false) }
    val currentState by rememberUpdatedState(state)
    val focus = remember { FocusRequester() }
    val direction = LocalLayoutDirection.current
    val bottomInset = contentPadding.calculateBottomPadding()

    // A title page or the tracker library asked for a search: the field shows the query it did not type.
    LaunchedEffect(state.asked) {
        if (EventRules.fieldTakesQuery(state.asked, taken)) text = state.query
        taken = state.asked
    }
    LaunchedEffect(findRequest) {
        if (findRequest > 0) runCatching { focus.requestFocus() }
    }
    // A tab that opens is ready to be typed in, and one that a page was popped back to is when there is nothing typed yet.
    val opening = remember { booleanArrayOf(true) }
    LaunchedEffect(active, autofocus) {
        if (active && autofocus && (opening[0] || text.isEmpty())) {
            opening[0] = false
            // The field takes the focus once it is on screen, which is after this effect first runs.
            withFrameNanos { }
            runCatching { focus.requestFocus() }
        }
    }
    val onTextChange: (String) -> Unit =
        remember(onEvent) {
            { value ->
                text = value
                onEvent(SearchEvent.QueryChanged(value))
            }
        }
    val onSubmit: (String) -> Unit = remember(onEvent) { { value -> onEvent(SearchEvent.Submit(value)) } }
    val kind = state.options.settings.contentKind
    val actions =
        remember(onEvent, library, kind) {
            SearchActions(
                onUseRecent = { query ->
                    text = query
                    onEvent(EventRules.recentTap(query))
                },
                onRemoveRecent = { query -> onEvent(SearchEvent.RemoveRecent(query)) },
                onClearRecent = { onEvent(SearchEvent.ClearRecent) },
                onCard = { item -> onEvent(EventRules.cardTap(item)) },
                onHeader = { item -> onEvent(EventRules.headerTap(item)) },
                onSuggestion = { suggestion -> onEvent(EventRules.suggestionTap(suggestion)) },
                onButton = { button ->
                    val event = StateRules.eventFor(button, currentState)
                    if (event != null) onEvent(event) else optionsOpen = true
                },
                onRefresh = { onEvent(SearchEvent.Refresh) },
                onCancel = {
                    text = ""
                    onEvent(SearchEvent.QueryChanged(""))
                },
                onOpenSource = { sourceId -> onEvent(SearchEvent.OpenSource(sourceId)) },
                library = library,
                kind = kind,
            )
        }
    LocalBackHandler.current(active && text.isNotEmpty()) { onTextChange("") }

    val layout = BodyRules.layoutOf(state, typed = text.isNotBlank())
    val names = remember(state.options) { BodyRules.askedNames(state) }
    val hint = LabelRules.hint(names).text()
    val summary = BodyRules.summaryOf(state, layout.body)?.text()
    val searched = state.phase != SearchPhase.Idle && text.isNotBlank()
    BoxWithConstraints(modifier.fillMaxSize().background(MintColors.Page).testTag(SearchTags.SCREEN)) {
        val look =
            SearchLook(
                wide = RailRules.fits(maxWidth.value),
                windowDp = maxWidth.value.toDouble(),
                bottomInset = bottomInset,
                animate = animate,
                pullToRefresh = pullToRefresh,
                closeKeyboardOnScroll = closeKeyboardOnScroll,
            )
        Column(
            Modifier
                .fillMaxSize()
                .padding(
                    start = contentPadding.calculateStartPadding(direction),
                    end = contentPadding.calculateEndPadding(direction),
                    top = contentPadding.calculateTopPadding(),
                ),
        ) {
            SearchBar(
                summary = summary,
                searched = searched,
                narrows = state.options.settings.narrowsSearch,
                onRefresh = actions.onRefresh,
                onOptions = { optionsOpen = true },
            )
            SearchField(text, hint, onTextChange, onSubmit, focus)
            SearchContent(state, layout, names, actions, look, grids, icons, Modifier.weight(1f).padding(top = 8.dp))
        }
        MessageToast(
            message = state.message,
            onShown = { id -> onEvent(SearchEvent.MessageShown(id)) },
            animate = animate,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .padding(bottom = bottomInset),
        )
    }
    if (optionsOpen) {
        SearchOptionsSheet(options = state.options, onEvent = onEvent, onDismiss = { optionsOpen = false }, animate = animate)
    }
}
