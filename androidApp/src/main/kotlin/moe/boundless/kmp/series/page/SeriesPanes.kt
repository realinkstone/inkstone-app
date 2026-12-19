package moe.boundless.kmp.series.page

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.series.SeriesPageSettings
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.kmp.series.SeriesTags
import moe.boundless.kmp.ui.TestTags
import moe.boundless.kmp.ui.panel.FadingEdges
import moe.boundless.kmp.ui.panel.SideInsets
import moe.boundless.kmp.ui.panel.bleedSides
import moe.boundless.kmp.ui.panel.fadingEdges
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens

/** What both layouts draw for the chapters, besides the list: the header with its model and actions, and the row context. */
internal data class ChapterParts(
    val headerModel: ChaptersHeaderModel,
    val search: ChapterSearchModel,
    val headerActions: ChaptersHeaderActions,
    val areaContext: ChapterAreaContext,
)

@Composable
internal fun ChapterParts.Header(modifier: Modifier = Modifier) {
    ChaptersHeader(model = headerModel, search = search, actions = headerActions, modifier = modifier)
}

/** The cover the backdrop draws, or null when the content rules hide it or there is none. */
private fun SeriesHeader.backdropCover(): ImageRef? = cover.takeIf { BackdropRecipes.shown(it != null, coverBlurred) }

/** The hoisted reads of a list's scroll that the backdrop and the bar make while drawing. */
private class ScrollReads(
    val backdrop: () -> Float,
    val bar: () -> Float,
    val banner: () -> Float,
)

@Composable
private fun rememberScrollReads(
    list: LazyListState,
    topInset: Dp,
): ScrollReads {
    val density = LocalDensity.current
    val backdropPx = with(density) { (topInset + BackdropRecipes.HEIGHT_DP.dp).toPx() }
    val rangePx = with(density) { NavBarRecipes.SOLID_RANGE_DP.dp.toPx() }
    return remember(list, backdropPx, rangePx) {
        ScrollReads(
            backdrop = { BackdropRecipes.scrolledPx(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, backdropPx) },
            bar = { NavBarRecipes.solid(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, rangePx) },
            banner = { BannerRecipes.scrolledPx(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset) },
        )
    }
}

/**
 * A phone's page (the Flutter tab dock): three pages in a pager, Info (the cover as the backdrop behind the details and the Continue
 * button), Read (the Chapters header and the chapters) and Comments, with the dock floating at the bottom. The pager and the dock stay
 * in step. Info and Read keep their own scroll position, and the lists are centered at the readable width from the medium class.
 */
@Composable
internal fun TabbedPane(
    header: SeriesHeader,
    state: SeriesUiState,
    actions: SeriesActions,
    scroll: SeriesScroll,
    parts: ChapterParts,
    nav: NavActions,
    topInset: Dp,
    bottomInset: Dp,
    sides: SideInsets,
    comments: @Composable (topPadding: Dp, bottomPadding: Dp) -> Unit,
    modifier: Modifier,
) {
    val reads = rememberScrollReads(scroll.info, topInset)
    val slot = resumeSlot(state.resume, state.chapters)
    val facts = remember(header, state.chapters.total) { heroFacts(header, state.chapters.total) }
    val pager = rememberPagerState(initialPage = state.openPane ?: SeriesPageSettings.PANE_INFO) { SeriesTab.entries.size }
    val scope = rememberCoroutineScope()
    val clearance = DockClearance + bottomInset
    // Rows end in a fade under the dock instead of running on beneath the system gesture handle.
    val underDock = bottomInset + Dimens.spaceM
    // The page the reader chose to open on is read with the settings, which can arrive after this page: jump once, before any swipe.
    val openPane = state.openPane
    var opened by rememberSaveable { mutableStateOf(openPane != null) }
    LaunchedEffect(openPane) {
        if (!opened && openPane != null) {
            opened = true
            pager.scrollToPage(openPane)
        }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { page -> if (SeriesPageSettings.isReopenable(page)) actions.paneShown(page) }
    }
    val selected = SeriesTab.entries[pager.targetPage]
    val select: (SeriesTab) -> Unit = remember(pager, scope) { { tab -> scope.launch { pager.animateScrollToPage(tab.ordinal) } } }
    Box(modifier = modifier.fillMaxSize()) {
        SteadyPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { it }) { page ->
            when (SeriesTab.entries[page]) {
                SeriesTab.Info -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        SeriesBackdrop(
                            cover = header.backdropCover(),
                            topInset = topInset,
                            scrolled = reads.backdrop,
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                        state.banner?.let { SeriesCoverBanner(banner = it, scrolled = reads.banner) }
                        state.panorama?.let { SeriesPanoramaLayer(panorama = it, topInset = topInset, scrolled = reads.banner) }
                        PullToRefreshBox(
                            isRefreshing = state.isRefreshing,
                            onRefresh = actions.refresh,
                            modifier = Modifier.fillMaxSize().padding(top = topInset + NavBarHeight),
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                LazyColumn(
                                    state = scroll.info,
                                    modifier =
                                        Modifier
                                            .widthIn(max = Dimens.readableMaxWidth)
                                            .fillMaxSize()
                                            .fadingEdges(
                                                topOpaqueFrom = FadingEdges.LIST_FADE,
                                                topStrength = reads.bar,
                                                bottomFade = underDock,
                                            ).tag(SeriesTags.INFO_PANE),
                                    contentPadding = PaddingValues(bottom = clearance),
                                ) {
                                    infoItems(
                                        header = header,
                                        facts = facts,
                                        synopsisExpanded = state.synopsisExpanded,
                                        tapToExpandInfo = state.tapToExpandInfo,
                                        slot = slot,
                                        actions = actions,
                                    )
                                }
                            }
                        }
                    }
                }

                SeriesTab.Read -> {
                    PullToRefreshBox(
                        isRefreshing = state.isRefreshing,
                        onRefresh = actions.refresh,
                        modifier = Modifier.fillMaxSize().padding(top = topInset + NavBarHeight),
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                            Column(modifier = Modifier.widthIn(max = Dimens.readableMaxWidth).fillMaxSize()) {
                                parts.Header()
                                LazyColumn(
                                    state = scroll.chapters,
                                    modifier =
                                        Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .fadingEdges(topOpaqueFrom = FadingEdges.LIST_FADE, bottomFade = underDock)
                                            .tag(TestTags.SERIES_CHAPTERS),
                                    contentPadding = PaddingValues(top = FadingEdges.LIST_FADE, bottom = clearance),
                                ) {
                                    chapterOrVolumeArea(state = state, context = parts.areaContext)
                                }
                            }
                        }
                    }
                }

                SeriesTab.Comments -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Box(modifier = Modifier.widthIn(max = Dimens.readableMaxWidth).fillMaxSize()) {
                            comments(topInset + NavBarHeight, clearance)
                        }
                    }
                }
            }
        }
        SeriesNavBar(
            actions = nav,
            topInset = topInset,
            // Over Info it turns into the page color as the details scroll under it. Read and Comments start below the bar and run on
            // the page's own ground, so the bar stays clear there and no band cuts the ground, as in the Flutter page.
            solid = { if (selected == SeriesTab.Info) reads.bar() else 0f },
            modifier = Modifier.align(Alignment.TopStart),
            sides = sides,
        )
        SeriesDock(
            selected = selected,
            onSelect = select,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = Dimens.spaceM),
        )
    }
}

/**
 * The details on the left, with the backdrop behind them, and the chapters on the right, each scrolling alone. The bar spans both
 * and stays clear: nothing scrolls under it.
 */
@Composable
internal fun TwoPane(
    header: SeriesHeader,
    state: SeriesUiState,
    actions: SeriesActions,
    scroll: SeriesScroll,
    parts: ChapterParts,
    nav: NavActions,
    topInset: Dp,
    bottomInset: Dp,
    sides: SideInsets,
    comments: @Composable (topPadding: Dp, bottomPadding: Dp) -> Unit,
    modifier: Modifier,
) {
    val reads = rememberScrollReads(scroll.info, topInset)
    val slot = resumeSlot(state.resume, state.chapters)
    val facts = remember(header, state.chapters.total) { heroFacts(header, state.chapters.total) }
    var rightTab by rememberSaveable { mutableStateOf(SeriesTab.Read) }
    // Rows end in a fade at the bottom edge, so none runs on beneath the system gesture handle.
    val underEdge = bottomInset + Dimens.spaceM
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val infoWidth = infoPaneWidthDp(maxWidth.value).dp
        // The artwork runs on under a display cutout at the start, which the details keep clear of.
        val artwork = Modifier.width(infoWidth).bleedSides(SideInsets(start = sides.start)).align(Alignment.TopStart)
        SeriesBackdrop(
            cover = header.backdropCover(),
            topInset = topInset,
            scrolled = reads.backdrop,
            modifier = artwork,
        )
        state.banner?.let {
            SeriesCoverBanner(banner = it, scrolled = reads.banner, modifier = artwork)
        }
        state.panorama?.let {
            SeriesPanoramaLayer(
                panorama = it,
                topInset = topInset,
                scrolled = reads.banner,
                modifier = artwork,
            )
        }
        Row(modifier = Modifier.fillMaxSize().padding(top = topInset + NavBarHeight)) {
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = actions.refresh,
                modifier = Modifier.width(infoWidth).fillMaxHeight(),
            ) {
                LazyColumn(
                    state = scroll.info,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .fadingEdges(topOpaqueFrom = FadingEdges.LIST_FADE, topStrength = reads.bar, bottomFade = underEdge)
                            .tag(SeriesTags.INFO_PANE),
                    contentPadding = PaddingValues(bottom = Dimens.spaceXl + bottomInset),
                ) {
                    infoItems(
                        header = header,
                        facts = facts,
                        synopsisExpanded = state.synopsisExpanded,
                        tapToExpandInfo = state.tapToExpandInfo,
                        slot = slot,
                        actions = actions,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                SeriesDock(
                    selected = rightTab,
                    onSelect = { rightTab = it },
                    tabs = listOf(SeriesTab.Read, SeriesTab.Comments),
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = Dimens.spaceS),
                )
                if (rightTab == SeriesTab.Comments) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) { comments(0.dp, Dimens.spaceXl + bottomInset) }
                } else {
                    PullToRefreshBox(
                        isRefreshing = state.isRefreshing,
                        onRefresh = actions.refresh,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            parts.Header()
                            LazyColumn(
                                state = scroll.chapters,
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .fadingEdges(topOpaqueFrom = FadingEdges.LIST_FADE, bottomFade = underEdge)
                                        .tag(TestTags.SERIES_CHAPTERS),
                                contentPadding = PaddingValues(top = FadingEdges.LIST_FADE, bottom = Dimens.spaceXl + bottomInset),
                            ) {
                                chapterOrVolumeArea(state = state, context = parts.areaContext)
                            }
                        }
                    }
                }
            }
        }
        SeriesNavBar(actions = nav, topInset = topInset, solid = { 0f }, modifier = Modifier.align(Alignment.TopStart), sides = sides)
    }
}
