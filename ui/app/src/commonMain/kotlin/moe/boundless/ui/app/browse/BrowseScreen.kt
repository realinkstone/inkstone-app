package moe.boundless.ui.app.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.browse.BrowseHomeEvent
import moe.boundless.feature.browse.BrowseHomeUiState
import moe.boundless.feature.browse.BrowsePill
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.browse.catalog.CatalogKind
import moe.boundless.ui.app.LocalBackHandler
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.browse_pill_boundless
import moe.boundless.ui.app.resources.browse_title
import moe.boundless.ui.app.resources.catalogue_pill_all
import moe.boundless.ui.mint.LocalCompactTops
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.rememberEntrances
import org.jetbrains.compose.resources.stringResource

/**
 * The Browse tab: its name as the headline, the tabs under it (the Boundless page, All Sources when it is offered, then one tab for
 * each enabled source) and the page of the chosen tab, which scrolls with them. The bar over it says the title once the headline has
 * scrolled away and, for a source, holds its search and genre filter; a copy of the tabs stays pinned under the bar once they have
 * scrolled off. Stateless: it shows [state] and, for the chosen source, [sourceState] in the bar, sends [onEvent] and [onSourceEvent],
 * and asks the shell to open the Sources page under More through [onOpenSources]. The pages of All Sources and of a source are made by
 * the host, which owns their state holders, so [allSourcesPage] and [sourcePage] are slots that put the [BrowseFrame] first in their list.
 * A rise of [findRequest] opens the search of the chosen source, as Ctrl+F does on a desktop. On All Sources the bar offers [kind]
 * (Comics or Novels) and sends a change to [onKind]; null leaves it out. A source with both offers its own two way switch.
 */
@Composable
public fun BrowseScreen(
    state: BrowseHomeUiState,
    onEvent: (BrowseHomeEvent) -> Unit,
    onOpenSources: () -> Unit,
    sourceState: SourceBrowseUiState?,
    onSourceEvent: (SourceBrowseEvent) -> Unit,
    allSourcesPage: @Composable (frame: BrowseFrame) -> Unit,
    sourcePage: @Composable (sourceId: String, frame: BrowseFrame) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    findRequest: Int = 0,
    kind: CatalogKind? = null,
    onKind: (CatalogKind) -> Unit = {},
) {
    val body = browseHomeBody(state)
    val sourceId = (body as? BrowseHomeBody.Source)?.sourceId
    val selected =
        when (body) {
            is BrowseHomeBody.Source -> BrowsePill.Source(body.sourceId)
            BrowseHomeBody.All -> BrowsePill.All
            else -> BrowsePill.Info
        }
    val bar = rememberSourceBrowseBar(key = sourceId, state = sourceState.takeIf { sourceId != null }, onEvent = onSourceEvent)
    LocalBackHandler.current(bar.search.open, bar.onSearchClose)
    var handledFind by remember { mutableIntStateOf(findRequest) }
    LaunchedEffect(findRequest) {
        if (findRequest == handledFind) return@LaunchedEffect
        handledFind = findRequest
        if (bar.ready) bar.onSearchOpen()
    }
    val tabs = remember(state.sources, state.allSourcesOffered) { BrowseTabs.of(state) }
    val boundless = stringResource(Res.string.browse_pill_boundless)
    val allWords = stringResource(Res.string.catalogue_pill_all)
    val names = remember(state.sources) { state.sources.associate { it.id to it.name } }
    val label: (BrowsePill) -> String =
        remember(boundless, allWords, names) {
            { pill ->
                when (pill) {
                    BrowsePill.Info -> boundless
                    BrowsePill.All -> allWords
                    is BrowsePill.Source -> names[pill.sourceId].orEmpty()
                }
            }
        }
    val onSelect: (BrowsePill) -> Unit = remember(onEvent) { { pill -> onEvent(BrowseHomeEvent.SelectPill(pill)) } }
    // A switch to another page starts it at the top.
    val gridState = remember(BrowseTabs.key(selected)) { LazyGridState() }
    val entrances = rememberEntrances()
    // The entrance plays when Browse is shown, not again on a switch between its pages.
    val firstPill = remember { selected }
    val switched = remember { BooleanArray(1) }
    if (selected != firstPill && !switched[0]) {
        switched[0] = true
        entrances.settle()
    }
    val headlineAnimates = animate && !switched[0]
    val tabsScroll = rememberScrollState()
    var headlinePx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val compact = LocalCompactTops.current
    val tabsTopPx = if (compact) with(density) { 10.dp.toPx() } else headlinePx + with(density) { 22.dp.toPx() }
    val gonePx = with(density) { BrowseRecipes.HEADLINE_GONE_DP.dp.toPx() }
    val pinned by remember(gridState, tabsTopPx) {
        derivedStateOf { BarRules.tabsPinned(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset, tabsTopPx) }
    }
    val titleShown by remember(gridState, compact) {
        derivedStateOf { compact || BarRules.titleShown(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset, gonePx) }
    }
    val title = stringResource(Res.string.browse_title)
    val frame =
        BrowseFrame(
            header = {
                BrowseHeader(
                    headline = title,
                    tabs = tabs,
                    selected = selected,
                    label = label,
                    onSelect = onSelect,
                    animate = headlineAnimates,
                    onHeadlineSize = { headlinePx = it },
                    tabsScroll = tabsScroll,
                )
            },
            gridState = gridState,
            bottomInset = contentPadding.calculateBottomPadding(),
            entrances = entrances,
            animate = animate,
        )
    Column(modifier.fillMaxSize().background(MintColors.Page).testTag(BrowseTags.PAGE)) {
        Spacer(Modifier.height(contentPadding.calculateTopPadding()))
        BrowseBar(
            title = title,
            bar = bar.takeIf { sourceId != null },
            titleShown = titleShown,
            kind = if (body == BrowseHomeBody.All) kind else sourceKind(sourceState, sourceId),
            onKind =
                if (body ==
                    BrowseHomeBody.All
                ) {
                    onKind
                } else {
                    { picked ->
                        sourceMedium(picked)?.let { onSourceEvent(SourceBrowseEvent.SelectMedium(it)) }
                            ?: Unit
                    }
                },
            kindAllowsAll = body == BrowseHomeBody.All,
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (body) {
                BrowseHomeBody.Loading -> LoadingPage(frame)
                BrowseHomeBody.Info -> BoundlessInfoPage(frame, onOpenSources)
                BrowseHomeBody.All -> allSourcesPage(frame)
                is BrowseHomeBody.Source -> sourcePage(body.sourceId, frame)
            }
            if (pinned && tabs.size > 1) {
                Column(
                    Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .background(MintColors.Page)
                        .testTag(BrowseTags.TABS_PINNED),
                ) { BrowseTabRow(tabs, selected, label, onSelect) }
            }
        }
    }
    if (sourceId != null && sourceState != null) SourceBrowseSheet(bar, sourceState, onSourceEvent, animate)
}

/** The page while the installed list is read: the header and a sweep along the top, so the tabs do not lose a few a moment later. */
@Composable
private fun LoadingPage(frame: BrowseFrame) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(1),
        modifier = Modifier.fillMaxSize(),
        state = frame.gridState,
    ) {
        item(key = HEADER_KEY, contentType = HEADER_CONTENT_TYPE, span = { GridItemSpan(maxLineSpan) }) { frame.header() }
        item(key = LOADING_KEY, span = { GridItemSpan(maxLineSpan) }) { LoadingStrip(frame.animate) }
    }
}

private const val LOADING_KEY = "loading"

/** The chosen medium of a source that has comics and novels, as the bar's kind; null for a source of one kind. */
internal fun sourceKind(
    state: SourceBrowseUiState?,
    sourceId: String?,
): CatalogKind? {
    if (state == null || sourceId == null || !state.showMediumToggle || state.source?.id != sourceId) return null
    return if (state.medium == SourceMedium.Novel) CatalogKind.Novels else CatalogKind.Comics
}

/** The medium a source is asked for when the bar's kind is picked; All is no choice on a source. */
internal fun sourceMedium(kind: CatalogKind): SourceMedium? =
    when (kind) {
        CatalogKind.Comics -> SourceMedium.Comics
        CatalogKind.Novels -> SourceMedium.Novel
        CatalogKind.All -> null
    }
