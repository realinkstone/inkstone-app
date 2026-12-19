package moe.boundless.ui.app.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.feature.browse.BrowseAvailability
import moe.boundless.feature.browse.BrowsePill
import moe.boundless.feature.browse.FeedSection
import moe.boundless.feature.browse.SectionPhase
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.browse.TitleCard
import moe.boundless.ui.app.LocalBackHandler
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.browse_pull_refresh
import moe.boundless.ui.app.resources.browse_release_refresh
import moe.boundless.ui.mint.LocalCompactTops
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.PullToRefresh
import moe.boundless.ui.mint.rememberEntrances
import org.jetbrains.compose.resources.stringResource

/** Keys and content types of the items of the List layout. Int keys cannot meet the string id of a feed, so none can clash. */
private const val HERO_KEY: Int = -10
private const val RANKED_KEY: Int = -12
private const val CHECK_KEY: Int = -13
private const val SECTION_TYPE = "section"
private const val HERO_TYPE = "hero"
private const val RANKED_TYPE = "ranked"
private const val CHECK_TYPE = "security_check"

/** The space between two blocks of the List layout, and the room under the last. */
private const val SECTION_GAP_DP = 24
private const val BOTTOM_EXTRA_DP = 32

/** The security check this feed failed on, when that is why it failed: the site's browser finishes it. */
internal fun FeedSection.securityCheck(): ScreenError? =
    (phase as? SectionPhase.Failed)?.error?.takeIf { it.kind == ErrorKind.Challenge && it.challengeOrigin != null }

/**
 * A source's page under the tabs of Browse, or on its own: the List layout (a hero of the lead feed, a ranked row after it and a rail
 * for every other feed), or the cover grid of one feed with its chips, or the words of the state that replaces them. Pulling down asks
 * the source again. The page puts the header of [frame] first in its list, so the headline and the tabs scroll with it. Stateless: it
 * shows [state] and sends [onEvent]; Play, the library and a security check go to [actions].
 */
@Composable
public fun SourcePage(
    state: SourceBrowseUiState,
    onEvent: (SourceBrowseEvent) -> Unit,
    frame: BrowseFrame,
    actions: SourceBrowseActions,
    modifier: Modifier = Modifier,
    pullToRefresh: Boolean = true,
) {
    val sourceId = state.source?.id.orEmpty()
    val onTap: (TitleCard) -> Unit = remember(onEvent) { { card -> onEvent(card.tapEvent()) } }
    val context = remember(sourceId, state.marks, onTap, actions) { TitleCellContext(sourceId, state.marks, onTap, actions) }
    val ready = state.availability == BrowseAvailability.Ready
    val sections = ready && state.showsSections
    val body = sourceBrowseBody(state)
    PullToRefresh(
        refreshing = state.paging.isReplacing,
        onRefresh = { onEvent(SourceBrowseEvent.Refresh) },
        enabled = pullToRefresh && ready && !sections,
        animate = frame.animate,
        pullWords = stringResource(Res.string.browse_pull_refresh),
        releaseWords = stringResource(Res.string.browse_release_refresh),
        modifier = modifier.fillMaxSize().testTag(BrowseTags.PULL),
    ) {
        if (sections) {
            SectionsPage(state, onEvent, frame, context)
        } else {
            SourceGridPage(state, body, onEvent, frame, context)
        }
    }
}

/**
 * The List layout of a source, made for video: the lead feed is a hero and a row of ranked posters after it, and every other feed a
 * titled rail with See all. A block has its own loading, empty and failed state, so one feed that fails costs only its own row. The
 * feeds that failed on a security check are answered once, up front, with the card the full page shows.
 */
@Composable
private fun SectionsPage(
    state: SourceBrowseUiState,
    onEvent: (SourceBrowseEvent) -> Unit,
    frame: BrowseFrame,
    context: TitleCellContext,
    modifier: Modifier = Modifier,
) {
    val sections = state.sections
    val lead = sections.firstOrNull()
    val leads = sections.leadsWithHero()
    val ready = lead?.phase as? SectionPhase.Ready
    val heroCards = ready?.items?.take(BrowseRecipes.HERO_COUNT)
    val rankedCards =
        ready
            ?.items
            ?.drop(BrowseRecipes.HERO_COUNT)
            ?.take(BrowseRecipes.RANKED_COUNT)
            .orEmpty()
    // Numerals and the "#3 in" line belong to a ranking (popular, trending), not to a feed in time order.
    val ranking = lead != null && RankedFeeds.isRanking(lead.feed.name)
    val checks = sections.filter { it.securityCheck() != null }
    val notice = checks.firstOrNull()?.securityCheck()
    val onSeeAll: (String) -> Unit = remember(onEvent) { { id -> onEvent(SourceBrowseEvent.OpenSeeAll(id)) } }
    val onRetry: (String) -> Unit = remember(onEvent) { { id -> onEvent(SourceBrowseEvent.RetrySection(id)) } }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val desktop = LocalMintDesktop.current
        val geometry =
            remember(maxWidth, desktop) {
                RailGeometry(maxWidth.value, if (desktop) Float.MAX_VALUE else BrowseRecipes.CONTENT_MAX_DP)
            }
        LazyVerticalGrid(
            columns = GridCells.Fixed(1),
            modifier = Modifier.fillMaxSize().testTag(BrowseTags.SECTIONS),
            state = frame.gridState,
            contentPadding = PaddingValues(bottom = frame.bottomInset + BOTTOM_EXTRA_DP.dp),
            verticalArrangement = Arrangement.spacedBy(SECTION_GAP_DP.dp),
        ) {
            item(key = HEADER_KEY, contentType = HEADER_CONTENT_TYPE) { frame.header() }
            if (notice != null) {
                item(key = CHECK_KEY, contentType = CHECK_TYPE) {
                    SourceFailed(
                        error = notice,
                        onRetry = { checks.forEach { onRetry(it.feed.id) } },
                        onVerify = context.actions.onVerify,
                        modifier = Modifier.testTag(BrowseTags.SECURITY_CHECK),
                    )
                }
            }
            val rest =
                if (leads && lead != null) {
                    item(key = HERO_KEY, contentType = HERO_TYPE) {
                        if (heroCards != null) SourceHero(heroCards, lead.feed.name, ranking, context) else HeroPlace()
                    }
                    if (heroCards != null && rankedCards.isNotEmpty()) {
                        item(key = RANKED_KEY, contentType = RANKED_TYPE) {
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                RailHeader(lead.feed.name, lead.feed.id, onSeeAll, geometry)
                                RankedRail(rankedCards, ranking, geometry, context)
                            }
                        }
                    }
                    sections.drop(1)
                } else {
                    sections
                }
            items(rest.filter { it.securityCheck() == null }, key = { it.feed.id }, contentType = { SECTION_TYPE }) { section ->
                SectionBlock(section, geometry, context, onSeeAll, onRetry)
            }
        }
    }
}

/**
 * One source's page on its own, pushed over the app: the bar with its back arrow, the name of the source as the headline, its search
 * and genre filter, and the page under them. [contentPadding] keeps it clear of the bars of the app. A rise of [findRequest] opens the
 * search, as Ctrl+F does on a desktop.
 */
@Composable
public fun SourceBrowseScreen(
    state: SourceBrowseUiState,
    onEvent: (SourceBrowseEvent) -> Unit,
    onBack: () -> Unit,
    actions: SourceBrowseActions,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    pullToRefresh: Boolean = true,
    animate: Boolean = true,
    findRequest: Int = 0,
) {
    val bar = rememberSourceBrowseBar(key = null, state = state, onEvent = onEvent)
    LocalBackHandler.current(bar.search.open, bar.onSearchClose)
    var handledFind by remember { mutableIntStateOf(findRequest) }
    LaunchedEffect(findRequest) {
        if (findRequest == handledFind) return@LaunchedEffect
        handledFind = findRequest
        if (bar.ready) bar.onSearchOpen()
    }
    val gridState = rememberLazyGridState()
    val entrances = rememberEntrances()
    var headlinePx by remember { mutableIntStateOf(0) }
    val gonePx = with(LocalDensity.current) { BrowseRecipes.HEADLINE_GONE_DP.dp.toPx() }
    val compact = LocalCompactTops.current
    val titleShown by remember(gridState, compact) {
        derivedStateOf { compact || BarRules.titleShown(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset, gonePx) }
    }
    val name = state.source?.name.orEmpty()
    val frame =
        BrowseFrame(
            header = {
                BrowseHeader(
                    headline = name,
                    tabs = emptyList(),
                    selected = BrowsePill.Info,
                    label = { "" },
                    onSelect = {},
                    animate = animate,
                    onHeadlineSize = { headlinePx = it },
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
            title = name,
            bar = bar,
            onBack = onBack,
            titleShown = titleShown,
            kind = sourceKind(state, state.source?.id),
            onKind = { picked -> sourceMedium(picked)?.let { onEvent(SourceBrowseEvent.SelectMedium(it)) } ?: Unit },
            kindAllowsAll = false,
        )
        SourcePage(state, onEvent, frame, actions, Modifier.weight(1f), pullToRefresh)
    }
    SourceBrowseSheet(bar, state, onEvent, animate)
}
