package moe.boundless.ui.app.library

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.feature.library.ContinueCard
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryUiState
import moe.boundless.ui.app.LocalBackHandler
import moe.boundless.ui.app.details.EditDetailsSheet
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.library_pull_refresh
import moe.boundless.ui.app.resources.library_release_refresh
import moe.boundless.ui.mint.LocalCompactTops
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.PullToRefresh
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs

/**
 * The Library tab in the Mint look, the same on every platform (design section 5.1). Stateless towards the holder: it shows [state],
 * sends [onEvent], and asks to open the Browse tab and the Local Files page through [onOpenBrowse] (null where there is no Browse tab:
 * the empty state then offers no way there) and [onOpenLocalFiles]. It keeps
 * only what the view owns: the text of the search field, whether the field and the sheets are open, and the scroll positions.
 * Navigation requests, the assignment sheet and the migration sheet are the host's.
 *
 * [backEnabled] is false while the host holds the back press (the summoned sidebar of Android), so that press reaches the host first
 * (see [LibraryBackRule]). [contentPadding] carries the insets: its top clears the status bar, its bottom the bar at the foot of the
 * app. [pullToRefresh] turns the touch pull off for a window with no touch, and [animate] turns the motion off for tests and for
 * reduced motion. [keyboard] is for a window with a keyboard and a mouse: the arrows move over the covers, Ctrl or Cmd with A picks
 * them all, Delete asks to remove the picked ones, and a drag across covers picks them. Each change of [findRequest] opens the search
 * field. [gridState] and [listState] let the host keep the scroll positions beyond the screen's own life.
 */
@Composable
public fun LibraryScreen(
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit,
    onOpenBrowse: (() -> Unit)?,
    onOpenLocalFiles: () -> Unit,
    modifier: Modifier = Modifier,
    backEnabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(),
    pullToRefresh: Boolean = true,
    animate: Boolean = true,
    keyboard: Boolean = false,
    findRequest: Int = 0,
    gridState: LazyGridState = rememberLazyGridState(),
    listState: LazyListState = rememberLazyListState(),
) {
    var searchOpen by rememberSaveable { mutableStateOf(state.narrowing.search.isNotBlank()) }
    var searchText by rememberSaveable { mutableStateOf(state.narrowing.search) }
    var focusSearch by remember { mutableStateOf(false) }
    var sortOpen by rememberSaveable { mutableStateOf(false) }
    var filtersOpen by rememberSaveable { mutableStateOf(false) }
    var moreOpen by rememberSaveable { mutableStateOf(false) }
    var selectionMoreOpen by rememberSaveable { mutableStateOf(false) }
    var removeOpen by rememberSaveable { mutableStateOf(false) }
    val currentSearch by rememberUpdatedState(state.narrowing.search)
    val send by rememberUpdatedState(onEvent)
    var handledFind by remember { mutableIntStateOf(findRequest) }
    LaunchedEffect(findRequest) {
        if (findRequest == handledFind) return@LaunchedEffect
        handledFind = findRequest
        searchOpen = true
        focusSearch = true
    }
    val focusManager = LocalFocusManager.current
    val root = remember { FocusRequester() }
    val firstCover = remember { FocusRequester() }
    var typing by remember { mutableStateOf(false) }
    var rootFocused by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(state)
    LaunchedEffect(keyboard) { if (keyboard) runCatching { root.requestFocus() } }
    // A field that leaves while it has the focus reports nothing, so the keys are the Library's again once it is gone.
    LaunchedEffect(searchOpen) { if (!searchOpen) typing = false }
    val keys =
        if (keyboard) {
            Modifier
                .focusRequester(root)
                .onFocusChanged { rootFocused = it.isFocused }
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (typing) return@onPreviewKeyEvent false
                    when (val key = event.libraryKey()) {
                        LibraryKey.SelectAll -> {
                            send(LibraryEvent.SelectAll)
                            true
                        }

                        LibraryKey.Remove -> {
                            val picked = latest.selection
                            if (picked.active && picked.count > 0 && latest.bulk == null) removeOpen = true
                            picked.active
                        }

                        is LibraryKey.Move -> {
                            if (rootFocused) runCatching { firstCover.requestFocus() } else focusManager.moveFocus(key.direction)
                            true
                        }

                        null -> {
                            false
                        }
                    }
                }
        } else {
            Modifier
        }

    // The text settles, then it is sent. The event is built after the wait, so a submit that came first is not sent twice.
    LaunchedEffect(searchText) {
        if (SearchRules.eventFor(searchText, currentSearch) == null) return@LaunchedEffect
        delay(SearchRules.delayMillis(searchText))
        SearchRules.eventFor(searchText, currentSearch)?.let { send(it) }
    }
    val closeSearch: () -> Unit =
        remember {
            {
                searchOpen = false
                focusSearch = false
                searchText = ""
            }
        }
    val clearFilters: () -> Unit =
        remember(onEvent, closeSearch) {
            {
                closeSearch()
                onEvent(LibraryEvent.ClearFilters)
            }
        }
    val backHandler = LocalBackHandler.current
    backHandler(LibraryBackRule.selectionClears(state.selection.count, backEnabled)) { onEvent(LibraryEvent.ClearSelection) }
    backHandler(LibraryBackRule.searchCloses(searchOpen, state.selection.active, backEnabled), closeSearch)

    // Selection mode with nothing picked is left, as the Flutter screen leaves it, so back never skips a bar that is showing.
    val leaveSelection = SelectionRules.shouldLeave(state.selection)
    LaunchedEffect(leaveSelection) { if (leaveSelection) onEvent(LibraryEvent.ClearSelection) }
    LaunchedEffect(state.selection.active) {
        if (!state.selection.active) {
            removeOpen = false
            selectionMoreOpen = false
        }
    }

    val barActions =
        remember(onEvent, closeSearch) {
            LibraryBarActions(
                onSearchOpen = {
                    searchOpen = true
                    focusSearch = true
                },
                onSearchClose = closeSearch,
                onSearchFocused = { focusSearch = false },
                onSearchFocusChange = { typing = it },
                onSearchTextChange = { searchText = it },
                onSearchSubmit = { SearchRules.eventFor(searchText, currentSearch)?.let { onEvent(it) } },
                onSortOpen = { sortOpen = true },
                onFiltersOpen = { filtersOpen = true },
                onMoreOpen = { moreOpen = true },
            )
        }
    val onMessageShown: (Long) -> Unit = remember(onEvent) { { id -> onEvent(LibraryEvent.MessageShown(id)) } }
    val direction = LocalLayoutDirection.current
    val bottomInset = contentPadding.calculateBottomPadding()
    val header = HeaderRules.of(state)
    val headerShown = !state.selection.active && !searchOpen
    val headlineGonePx = with(LocalDensity.current) { HeroRecipes.HEADLINE_GONE_DP.dp.toPx() }
    val compact = LocalCompactTops.current
    val gridMode = state.look.displayMode == LibraryDisplayMode.Grid || state.look.displayMode == LibraryDisplayMode.CompactGrid
    val titleShown by remember(gridState, listState, gridMode, headerShown, headlineGonePx, compact) {
        derivedStateOf {
            val index = if (gridMode) gridState.firstVisibleItemIndex else listState.firstVisibleItemIndex
            val offset = if (gridMode) gridState.firstVisibleItemScrollOffset else listState.firstVisibleItemScrollOffset
            compact || ScrollRules.titleShown(headerShown, index, offset, headlineGonePx)
        }
    }

    val menuContext = remember(state.selection.count, onEvent) { CardMenuContext(state.selection.count, onEvent) }
    CompositionLocalProvider(LocalCardMenuContext provides menuContext) {
        Box(modifier.fillMaxSize().background(MintColors.Page)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .then(keys)
                    .padding(
                        start = contentPadding.calculateStartPadding(direction),
                        end = contentPadding.calculateEndPadding(direction),
                        top = contentPadding.calculateTopPadding(),
                    ),
            ) {
                if (state.selection.active) {
                    SelectionBar(state = state, onEvent = onEvent, onRemove = { removeOpen = true }, onMore = { selectionMoreOpen = true })
                } else {
                    LibraryBar(
                        header = header,
                        search = LibrarySearchModel(open = searchOpen, text = searchText, focusOnOpen = focusSearch),
                        filtersActive = state.narrowing.facetsActive,
                        actions = barActions,
                        titleShown = titleShown,
                    )
                }
                BulkProgressStrip(state.bulk, animate)
                state.health?.takeUnless { state.selection.active }?.let { health ->
                    LibraryHealthBanner(
                        health = health,
                        onFind = { onEvent(LibraryEvent.FindMissingSources) },
                        onMigrate = { onEvent(LibraryEvent.MigrateMissing) },
                        onDismiss = { onEvent(LibraryEvent.DismissHealth) },
                    )
                }
                LibraryContent(
                    state = state,
                    header = header,
                    headerShown = headerShown,
                    onEvent = onEvent,
                    onOpenBrowse = onOpenBrowse,
                    onClearFilters = clearFilters,
                    onOpenLocalFiles = onOpenLocalFiles,
                    gridState = gridState,
                    listState = listState,
                    bottomInset = bottomInset,
                    pullToRefresh = pullToRefresh,
                    animate = animate,
                    keyboard = keyboard,
                    focusFirst = firstCover,
                    modifier = Modifier.weight(1f),
                )
            }
            MessageToast(
                message = state.message,
                onShown = onMessageShown,
                animate = animate,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                        .padding(bottom = bottomInset),
            )
        }
    }
    if (sortOpen) {
        LibrarySortSheet(sort = state.sort, look = state.look, onEvent = onEvent, onDismiss = { sortOpen = false }, animate = animate)
    }
    if (filtersOpen) {
        LibraryFilterSheet(
            narrowing = state.narrowing,
            sourcePills = state.sourcePills,
            onEvent = onEvent,
            onClear = clearFilters,
            onDismiss = { filtersOpen = false },
            animate = animate,
        )
    }
    if (moreOpen) LibraryMoreSheet(onEvent = onEvent, onDismiss = { moreOpen = false }, animate = animate)
    if (selectionMoreOpen) {
        val enabled = SelectionRules.actions(state.selection.count, state.cards.size, state.bulk)
        val unpins = remember(state.cards, state.selection.keys) { SelectionRules.pinUnpins(state.cards, state.selection) }
        val actions =
            remember(onEvent) {
                SelectionMoreActions(
                    onSelectAll = { onEvent(LibraryEvent.SelectAll) },
                    onInvert = { onEvent(LibraryEvent.InvertSelection) },
                    onMarkRead = { onEvent(LibraryEvent.MarkSelectedRead) },
                    onMarkUnread = { onEvent(LibraryEvent.MarkSelectedUnread) },
                    onMigrate = { onEvent(LibraryEvent.MigrateSelected) },
                    onEditDetails = { onEvent(LibraryEvent.EditDetails) },
                    onTogglePin = { onEvent(LibraryEvent.TogglePinSelected) },
                )
            }
        SelectionMoreSheet(
            enabled = enabled,
            unpins = unpins,
            actions = actions,
            onDismiss = { selectionMoreOpen = false },
            animate = animate,
        )
    }
    state.details?.let { sheet ->
        EditDetailsSheet(
            details = sheet.details,
            onSave = { title, rating -> onEvent(LibraryEvent.SaveDetails(title, rating)) },
            onDismiss = { onEvent(LibraryEvent.DismissDetails) },
            animate = animate,
        )
    }
    if (removeOpen) {
        RemoveDialog(
            count = state.selection.count,
            onConfirm = {
                removeOpen = false
                onEvent(LibraryEvent.RemoveSelected)
            },
            onDismiss = { removeOpen = false },
            animate = animate,
        )
    }
    state.chapterChoices?.let { choices ->
        ChapterQuestionDialog(
            choices = choices,
            onChoose = { id -> onEvent(LibraryEvent.ChooseChapter(id)) },
            onDismiss = { onEvent(LibraryEvent.DismissChapterChoices) },
            animate = animate,
        )
    }
}

@Composable
private fun SelectionBar(
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit,
    onRemove: () -> Unit,
    onMore: () -> Unit,
) {
    val selection = state.selection
    val enabled = SelectionRules.actions(selection.count, state.cards.size, state.bulk)
    val actions =
        remember(onEvent, onRemove, onMore) {
            SelectionBarActions(
                onClose = { onEvent(LibraryEvent.ClearSelection) },
                onMoveToCategory = { onEvent(LibraryEvent.MoveSelectedToCategory) },
                onRemove = onRemove,
                onMore = onMore,
            )
        }
    LibrarySelectionBar(count = selection.count, enabled = enabled, actions = actions)
}

/**
 * Everything under the bar, as one page that scrolls: the title and the titles to continue, the shelves and chips, then the cards.
 * The shelves and chips keep a copy pinned under the bar once they scroll off the top. While nothing is loaded the header and the
 * shelves stand above the message instead.
 */
@Composable
private fun LibraryContent(
    state: LibraryUiState,
    header: HeaderText?,
    headerShown: Boolean,
    onEvent: (LibraryEvent) -> Unit,
    onOpenBrowse: (() -> Unit)?,
    onClearFilters: () -> Unit,
    onOpenLocalFiles: () -> Unit,
    gridState: LazyGridState,
    listState: LazyListState,
    bottomInset: Dp,
    pullToRefresh: Boolean,
    animate: Boolean,
    keyboard: Boolean,
    focusFirst: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val body = BodyRules.bodyOf(state)
    val chipsShown = state.look.showFilterChips
    val railShown = BodyRules.railVisible(state)
    val shelvesShown = railShown || chipsShown
    val leadingCount = (if (headerShown) 1 else 0) + (if (shelvesShown) 1 else 0)
    ScrollToTopOnQuery(state = state, gridState = gridState, listState = listState, settleIndex = ScrollRules.settleIndex(leadingCount))
    val onSelectTab: (String) -> Unit = remember(onEvent) { { id -> onEvent(LibraryEvent.SelectTab(id)) } }
    val onSelectChip = remember(onEvent) { { filter: LibraryProgressFilter -> onEvent(LibraryEvent.SetProgressFilter(filter)) } }
    val onContinue: (ContinueCard) -> Unit = remember(onEvent) { { card -> onEvent(TapRules.tapContinue(card)) } }
    val onRetry: () -> Unit = remember(onEvent) { { onEvent(LibraryEvent.Retry) } }
    val onRefresh: () -> Unit = remember(onEvent) { { onEvent(LibraryEvent.Refresh) } }
    val onEmptyAction: (EmptyAction) -> Unit =
        remember(onOpenBrowse, onClearFilters, onOpenLocalFiles) {
            { action ->
                when (action) {
                    EmptyAction.Browse -> onOpenBrowse?.invoke()
                    EmptyAction.ClearFilters -> onClearFilters()
                    EmptyAction.ImportFiles -> onOpenLocalFiles()
                }
            }
        }
    val shelvesAvailable = railShown && state.tabs.size > 1 && !state.selection.active
    // A swipe over the titles moves along the chips when they show, else along the shelves; the shelf rail keeps its own swipe.
    val bodySwipe = !state.selection.active && (chipsShown || shelvesAvailable)
    val shelfIds = remember(state.tabs) { state.tabs.map { it.id } }
    val slide = rememberSlide(chip = state.narrowing.progress, shelf = state.selectedTabId, shelves = shelfIds, animate = animate)
    val swipe =
        Modifier.titleSwipe(bodySwipe) { travel, threshold ->
            if (chipsShown) {
                ChipSwipeRules.target(state.narrowing.progress, travel, threshold)?.let(onSelectChip)
            } else {
                ChipSwipeRules.shelf(shelfIds, state.selectedTabId, travel, threshold)?.let(onSelectTab)
            }
        }
    val headerContent: @Composable (List<ContinueCard>) -> Unit = { cards ->
        LibraryHeader(
            header = header,
            continueCards = cards,
            style = state.look.continueRailStyle,
            showNew = state.look.badges.newChapters,
            onContinue = onContinue,
            animate = animate,
        )
    }
    val shelvesContent: @Composable () -> Unit = {
        Column {
            if (railShown) {
                LibraryRail(
                    tabs = state.tabs,
                    selectedId = state.selectedTabId,
                    onSelect = onSelectTab,
                    modifier =
                        Modifier.stripSwipe(shelvesAvailable) { travel, threshold ->
                            ChipSwipeRules.shelf(shelfIds, state.selectedTabId, travel, threshold)?.let(onSelectTab)
                        },
                )
            }
            if (chipsShown) {
                LibraryChips(
                    selected = state.narrowing.progress,
                    onSelect = onSelectChip,
                    modifier =
                        Modifier.stripSwipe(!state.selection.active) { travel, threshold ->
                            ChipSwipeRules.target(state.narrowing.progress, travel, threshold)?.let(onSelectChip)
                        },
                )
            }
        }
    }
    if (body == LibraryBody.Cards) {
        val continueCards = if (BodyRules.continueVisible(state)) state.continueReading else emptyList()
        val pageHeader: @Composable () -> Unit = { headerContent(continueCards) }
        val leading = LibraryLeading(header = pageHeader.takeIf { headerShown }, shelves = shelvesContent.takeIf { shelvesShown })
        val gridMode = state.look.displayMode == LibraryDisplayMode.Grid || state.look.displayMode == LibraryDisplayMode.CompactGrid
        val railIndex = ScrollRules.settleIndex(leadingCount)
        val pinned by remember(gridState, listState, gridMode, railIndex, shelvesShown) {
            derivedStateOf {
                val index = if (gridMode) gridState.firstVisibleItemIndex else listState.firstVisibleItemIndex
                val offset = if (gridMode) gridState.firstVisibleItemScrollOffset else listState.firstVisibleItemScrollOffset
                shelvesShown && ScrollRules.pinned(index, offset, railIndex)
            }
        }
        Box(modifier.fillMaxSize().then(swipe)) {
            Box(Modifier.fillMaxSize().slideIn(slide)) {
                PullToRefresh(
                    refreshing = state.isRefreshing,
                    onRefresh = onRefresh,
                    enabled = pullToRefresh,
                    animate = animate,
                    pullWords = stringResource(Res.string.library_pull_refresh),
                    releaseWords = stringResource(Res.string.library_release_refresh),
                ) {
                    CardsArea(
                        state = state,
                        onEvent = onEvent,
                        gridState = gridState,
                        listState = listState,
                        bottomInset = bottomInset,
                        keyboard = keyboard,
                        focusFirst = focusFirst,
                        leading = leading,
                    )
                }
            }
            if (pinned) {
                Box(Modifier.align(Alignment.TopStart).fillMaxWidth().background(MintColors.Page)) { shelvesContent() }
            }
        }
    } else {
        Column(modifier.fillMaxSize().then(swipe).slideIn(slide)) {
            if (headerShown) headerContent(emptyList())
            if (shelvesShown) shelvesContent()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (body) {
                    LibraryBody.Loading -> {
                        LibraryLoading(density = state.look.density, animate = animate)
                    }

                    is LibraryBody.Failed -> {
                        LibraryFailed(error = body.error, onRetry = onRetry)
                    }

                    is LibraryBody.Empty -> {
                        LibraryEmpty(
                            reason = body.reason,
                            search = state.narrowing.search,
                            onAction = onEmptyAction,
                            canBrowse = onOpenBrowse != null,
                        )
                    }

                    LibraryBody.Cards -> {}
                }
            }
        }
    }
}

@Composable
private fun CardsArea(
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit,
    gridState: LazyGridState,
    listState: LazyListState,
    bottomInset: Dp,
    keyboard: Boolean,
    focusFirst: FocusRequester,
    leading: LibraryLeading,
) {
    val footer = BodyRules.footerOf(state.paging)
    when (state.look.displayMode) {
        LibraryDisplayMode.Grid, LibraryDisplayMode.CompactGrid -> {
            LibraryGrid(
                cards = state.cards,
                look = state.look,
                selection = state.selection,
                leading = leading,
                footer = footer,
                onEvent = onEvent,
                gridState = gridState,
                bottomInset = bottomInset,
                focusFirst = focusFirst,
                dragSelect = keyboard,
            )
        }

        LibraryDisplayMode.List, LibraryDisplayMode.DetailedList -> {
            LibraryList(
                cards = state.cards,
                look = state.look,
                selection = state.selection,
                leading = leading,
                footer = footer,
                onEvent = onEvent,
                listState = listState,
                bottomInset = bottomInset,
                focusFirst = focusFirst,
                dragSelect = keyboard,
            )
        }
    }
}

/**
 * Scrolls both lists back when the query changes (another tab, sort, chip, facet or search), because the list starts again from its
 * first page: a page below the header goes back to the shelves, so the new titles start under them, and one at the top stays at the
 * top. The first composition is not a change, so a tab that comes back keeps the position it saved.
 */
@Composable
private fun ScrollToTopOnQuery(
    state: LibraryUiState,
    gridState: LazyGridState,
    listState: LazyListState,
    settleIndex: Int,
) {
    val key = QueryKey.of(state)
    var applied by remember { mutableStateOf(key) }
    LaunchedEffect(key) {
        if (applied == key) return@LaunchedEffect
        applied = key
        gridState.scrollToItem(ScrollRules.landing(gridState.firstVisibleItemIndex, settleIndex))
        listState.scrollToItem(ScrollRules.landing(listState.firstVisibleItemIndex, settleIndex))
    }
}

/** How far the titles still have to slide in, from -1 (a step back) or 1 (a step on) to 0 at rest. */
@Composable
private fun rememberSlide(
    chip: LibraryProgressFilter,
    shelf: String,
    shelves: List<String>,
    animate: Boolean,
): Animatable<Float, AnimationVector1D> {
    val slide = remember { Animatable(0f) }
    var last by remember { mutableStateOf(Triple(chip, shelf, shelves)) }
    LaunchedEffect(chip, shelf) {
        val (lastChip, lastShelf, lastShelves) = last
        val direction =
            when {
                chip != lastChip -> if (chip.ordinal > lastChip.ordinal) 1f else -1f
                shelf != lastShelf -> if (shelves.indexOf(shelf) > lastShelves.indexOf(lastShelf)) 1f else -1f
                else -> 0f
            }
        last = Triple(chip, shelf, shelves)
        if (direction != 0f && animate) {
            slide.snapTo(direction)
            slide.animateTo(0f, tween(durationMillis = SLIDE_MILLIS))
        }
    }
    return slide
}

private fun Modifier.slideIn(slide: Animatable<Float, AnimationVector1D>): Modifier =
    graphicsLayer {
        val amount = slide.value
        translationX = amount * SLIDE_TRAVEL_DP.dp.toPx()
        alpha = 1f - SLIDE_FADE * abs(amount)
    }

private const val SLIDE_MILLIS = 260
private const val SLIDE_TRAVEL_DP = 72
private const val SLIDE_FADE = 0.6f
