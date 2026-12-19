package moe.boundless.ui.app.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.feature.browse.BrowsePill
import moe.boundless.feature.browse.catalog.CatalogCard
import moe.boundless.feature.browse.catalog.CatalogOrder
import moe.boundless.feature.browse.catalog.CatalogueGridEvent
import moe.boundless.feature.browse.catalog.CatalogueGridUiState
import moe.boundless.ui.app.LocalBackHandler
import moe.boundless.ui.app.library.GridRecipes
import moe.boundless.ui.app.library.LibraryFooter
import moe.boundless.ui.app.library.LibraryFooterContent
import moe.boundless.ui.app.library.LoadMoreEffect
import moe.boundless.ui.app.library.bleed
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.browse_bar_search
import moe.boundless.ui.app.resources.catalogue_back
import moe.boundless.ui.app.resources.catalogue_genre_label
import moe.boundless.ui.app.resources.catalogue_grid_empty_body
import moe.boundless.ui.app.resources.catalogue_grid_empty_title
import moe.boundless.ui.app.resources.catalogue_grid_subtitle
import moe.boundless.ui.app.resources.catalogue_grid_title
import moe.boundless.ui.app.resources.catalogue_order_chapters
import moe.boundless.ui.app.resources.catalogue_order_latest
import moe.boundless.ui.app.resources.catalogue_order_name
import moe.boundless.ui.app.resources.catalogue_order_popular
import moe.boundless.ui.app.resources.catalogue_search_hint
import moe.boundless.ui.app.resources.catalogue_tag_clear
import moe.boundless.ui.app.search.ColumnRules
import moe.boundless.ui.mint.Arrow
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMarkButton
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.MonoTabs
import moe.boundless.ui.mint.fadeUp
import moe.boundless.ui.mint.rememberEntrances
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Keys and content types of the full width items of the grid. An Int cannot equal the string id of a card, so none can clash. */
private const val STATE_KEY: Int = -6
private const val FOOTER_KEY: Int = -1
private const val STATE_TYPE = "state"
private const val FOOTER_TYPE = "footer"
private const val CARD_TYPE = "card"

/** What the grid shows in place of covers, or that it shows them. */
internal enum class CatalogueGridBody { Loading, Empty, Grid }

/** What the grid of the merged catalogue says and shows. Pure, so a test pins it. */
internal object CatalogueGridRules {
    /** The grid waits for the first page, and says so when the filter leaves nothing; once the end is reached an empty list is a fact. */
    fun bodyOf(state: CatalogueGridUiState): CatalogueGridBody =
        when {
            !state.isLoaded || (state.cards.isEmpty() && !state.endReached) -> CatalogueGridBody.Loading
            state.cards.isEmpty() -> CatalogueGridBody.Empty
            else -> CatalogueGridBody.Grid
        }

    /** What a tap on [card] of the grid asks: a hidden cover is shown first, a shown one is opened. */
    fun tapEvent(card: CatalogCard): CatalogueGridEvent =
        if (card.coverBlurred) CatalogueGridEvent.Reveal(card) else CatalogueGridEvent.Open(card)
}

/** The words of an order, in the tabs. */
internal fun CatalogOrder.words(): StringResource =
    when (this) {
        CatalogOrder.Latest -> Res.string.catalogue_order_latest
        CatalogOrder.Popular -> Res.string.catalogue_order_popular
        CatalogOrder.Name -> Res.string.catalogue_order_name
        CatalogOrder.Chapters -> Res.string.catalogue_order_chapters
    }

/**
 * The full grid of the merged catalogue, pushed over the app: the bar with its back arrow and a search that becomes a field, the
 * headline with the count of titles, the order as mono tabs, the genre in force as a line that clears it, and the covers, with the
 * next page asked for as the viewer nears the end. Stateless but for the text in the search field: everything goes out through
 * [onEvent], and [onBack] leaves. [contentPadding] keeps it clear of the bars of the app. A rise of [findRequest] opens the search, as
 * Ctrl+F does on a desktop.
 */
@Composable
public fun CatalogueGridScreen(
    state: CatalogueGridUiState,
    onEvent: (CatalogueGridEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    findRequest: Int = 0,
) {
    var searching by rememberSaveable { mutableStateOf(state.query.isNotEmpty()) }
    var text by rememberSaveable { mutableStateOf(state.query) }
    var focus by remember { mutableStateOf(false) }
    val closeSearch: () -> Unit =
        remember(onEvent) {
            {
                searching = false
                focus = false
                text = ""
                onEvent(CatalogueGridEvent.SetQuery(""))
            }
        }
    LocalBackHandler.current(searching, closeSearch)
    var handledFind by remember { mutableIntStateOf(findRequest) }
    LaunchedEffect(findRequest) {
        if (findRequest == handledFind) return@LaunchedEffect
        handledFind = findRequest
        searching = true
        focus = true
    }
    val gridState = rememberLazyGridState()
    val gonePx = with(LocalDensity.current) { BrowseRecipes.HEADLINE_GONE_DP.dp.toPx() }
    val titleShown by remember(gridState) {
        derivedStateOf { BarRules.titleShown(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset, gonePx) }
    }
    val title = stringResource(Res.string.catalogue_grid_title)
    Column(modifier.fillMaxSize().background(MintColors.Page).testTag(CatalogueTags.GRID_PAGE)) {
        Spacer(Modifier.height(contentPadding.calculateTopPadding()))
        GridBar(
            title = title,
            titleShown = titleShown,
            searching = searching,
            text = text,
            focusOnOpen = focus,
            onBack = onBack,
            onSearchOpen = {
                searching = true
                focus = true
            },
            onSearchClose = closeSearch,
            onFocused = { focus = false },
            onText = { value ->
                text = value
                onEvent(CatalogueGridEvent.SetQuery(value))
            },
        )
        CatalogueGrid(state, onEvent, title, gridState, contentPadding.calculateBottomPadding(), animate, Modifier.weight(1f))
    }
}

/** The bar: the arrow back, the title once the headline has scrolled away, and Search; or the search field in their place. */
@Composable
private fun GridBar(
    title: String,
    titleShown: Boolean,
    searching: Boolean,
    text: String,
    focusOnOpen: Boolean,
    onBack: () -> Unit,
    onSearchOpen: () -> Unit,
    onSearchClose: () -> Unit,
    onFocused: () -> Unit,
    onText: (String) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(MintMetrics.BarHeight)
            .padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter - ActionInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (searching) {
            BarSearchField(
                text = text,
                placeholder = stringResource(Res.string.catalogue_search_hint),
                focusOnOpen = focusOnOpen,
                onFocused = onFocused,
                onTextChange = onText,
                onSubmit = {},
                onClose = onSearchClose,
                modifier = Modifier.weight(1f).testTag(CatalogueTags.SEARCH_FIELD),
            )
        } else {
            MintMarkButton(
                stringResource(Res.string.catalogue_back),
                onBack,
                Modifier.testTag(CatalogueTags.BACK),
                contentAlignment = Alignment.CenterStart,
            ) { Arrow(MintColors.Bone, Modifier.size(14.dp).rotate(180f)) }
            BarTitle(title, titleShown, Modifier.weight(1f))
            MintTextAction(
                stringResource(Res.string.browse_bar_search),
                onSearchOpen,
                Modifier.testTag(CatalogueTags.SEARCH),
                description = stringResource(Res.string.catalogue_search_hint),
            )
        }
    }
}

/** The headline of the grid with how many titles it holds, the orders as tabs, and the genre in force when there is one. */
@Composable
private fun GridHeader(
    state: CatalogueGridUiState,
    title: String,
    onEvent: (CatalogueGridEvent) -> Unit,
    animate: Boolean,
) {
    val orders = CatalogOrder.entries
    val words = orders.associateWith { stringResource(it.words()) }
    Column(Modifier.fillMaxWidth()) {
        BrowseHeader(title, emptyList(), BrowsePill.Info, { "" }, {}, animate)
        if (state.isLoaded) {
            MonoLabel(
                pluralStringResource(Res.plurals.catalogue_grid_subtitle, state.total, state.total),
                Modifier.padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter, top = 10.dp).testTag(CatalogueTags.COUNT),
            )
        }
        Spacer(Modifier.height(14.dp))
        MonoTabs(
            options = orders,
            selected = state.order,
            label = { order -> words.getValue(order) },
            onSelect = { order -> onEvent(CatalogueGridEvent.SetOrder(order)) },
            modifier = Modifier.padding(horizontal = MintMetrics.Gutter),
            scrollable = true,
            tabModifier = { order -> Modifier.testTag(CatalogueTags.order(order.name)) },
        )
        if (state.tag.isNotEmpty()) {
            Row(
                Modifier.padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter, top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MonoLabel(stringResource(Res.string.catalogue_genre_label))
                MintTextAction(
                    text = "${state.tag} ×",
                    onClick = { onEvent(CatalogueGridEvent.ClearTag) },
                    modifier = Modifier.testTag(CatalogueTags.TAG_CLEAR),
                    tone = MintTone.Accent,
                    description = stringResource(Res.string.catalogue_tag_clear, state.tag),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}

/** The one full width item that holds the words of a state in place of the covers, out to the edges: a state keeps its own gutter. */
private fun LazyGridScope.stateItem(content: @Composable () -> Unit) {
    item(key = STATE_KEY, span = { GridItemSpan(maxLineSpan) }, contentType = STATE_TYPE) {
        Box(Modifier.bleed(MintMetrics.Gutter)) { content() }
    }
}

@Composable
private fun CatalogueGrid(
    state: CatalogueGridUiState,
    onEvent: (CatalogueGridEvent) -> Unit,
    title: String,
    gridState: LazyGridState,
    bottomInset: Dp,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    val entrances = rememberEntrances()
    val context = remember(onEvent) { CatalogueCellContext { card -> onEvent(CatalogueGridRules.tapEvent(card)) } }
    val body = CatalogueGridRules.bodyOf(state)
    LoadMoreEffect(
        cardCount = state.cards.size,
        leadingItems = 1,
        lastVisibleItemIndex = {
            gridState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index ?: -1
        },
        onLoadMore = { onEvent(CatalogueGridEvent.LoadMore) },
    )
    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns =
            remember(maxWidth) {
                ColumnRules.columnsOf((maxWidth - MintMetrics.Gutter * 2).value.toDouble(), maxWidth.value.toDouble(), 1.0)
            }
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize().testTag(CatalogueTags.GRID),
            state = gridState,
            contentPadding =
                PaddingValues(
                    start = MintMetrics.Gutter,
                    end = MintMetrics.Gutter,
                    bottom = bottomInset + GridRecipes.BOTTOM_PADDING_DP.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(GridRecipes.GAP_DOWN_DP.dp),
            horizontalArrangement = Arrangement.spacedBy(GridRecipes.GAP_ACROSS_DP.dp),
        ) {
            item(key = HEADER_KEY, span = { GridItemSpan(maxLineSpan) }, contentType = HEADER_CONTENT_TYPE) {
                Column(Modifier.bleed(MintMetrics.Gutter)) { GridHeader(state, title, onEvent, animate) }
            }
            when (body) {
                CatalogueGridBody.Loading -> {
                    stateItem { LoadingStrip(animate) }
                }

                CatalogueGridBody.Empty -> {
                    stateItem {
                        StateColumn(
                            headline = stringResource(Res.string.catalogue_grid_empty_title),
                            modifier = Modifier.testTag(CatalogueTags.GRID_EMPTY),
                            note = stringResource(Res.string.catalogue_grid_empty_body),
                        )
                    }
                }

                CatalogueGridBody.Grid -> {
                    itemsIndexed(state.cards, key = { _, card -> card.id }, contentType = { _, _ -> CARD_TYPE }) { index, card ->
                        val rise = Modifier.fadeUp(entrances, "card:${card.id}", index.coerceAtMost(columns * 2), animate)
                        CatalogueCell(card, context, rise)
                    }
                    if (state.isLoadingMore) {
                        item(key = FOOTER_KEY, span = { GridItemSpan(maxLineSpan) }, contentType = FOOTER_TYPE) {
                            LibraryFooterContent(LibraryFooter.Loading, onRetry = {})
                        }
                    }
                }
            }
        }
    }
}
