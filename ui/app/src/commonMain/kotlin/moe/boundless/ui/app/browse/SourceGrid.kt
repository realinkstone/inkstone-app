package moe.boundless.ui.app.browse

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.feature.browse.BrowseAvailability
import moe.boundless.feature.browse.FeedChip
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.ui.app.library.GridRecipes
import moe.boundless.ui.app.library.LibraryFooter
import moe.boundless.ui.app.library.LibraryFooterContent
import moe.boundless.ui.app.library.LoadMoreEffect
import moe.boundless.ui.app.library.bleed
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.browse_pin_feed
import moe.boundless.ui.app.resources.browse_see_all_back
import moe.boundless.ui.app.resources.browse_unpin_feed
import moe.boundless.ui.app.search.ColumnRules
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoTabs
import moe.boundless.ui.mint.fadeUp
import org.jetbrains.compose.resources.stringResource

/** Keys and content types of the full width items of the grid. An Int cannot equal the string id of a title, so none can clash. */
private const val FEED_ROW_KEY: Int = -4
private const val SEE_ALL_KEY: Int = -5
private const val FOOTER_KEY: Int = -1
private const val STATE_KEY: Int = -6
private const val FEED_ROW_TYPE = "feed_row"
private const val SEE_ALL_TYPE = "see_all"
private const val FOOTER_TYPE = "footer"
private const val STATE_TYPE = "state"
private const val TITLE_TYPE = "title"

/** The pin dot of a feed: its size, and how high it rides over the end of the tab's words. */
private const val PIN_DOT_RADIUS_DP = 2.5f
private const val PIN_DOT_TOP_DP = 8f

/** What a library footer says for the footer of a source's grid: the two have the same three states. */
private fun GridFooter.asLibraryFooter(): LibraryFooter =
    when (this) {
        GridFooter.None -> LibraryFooter.None
        GridFooter.Loading -> LibraryFooter.Loading
        is GridFooter.Failed -> LibraryFooter.Failed(error)
    }

/** The one full width item that holds the words of a state in place of the covers, out to the edges: a state keeps its own gutter. */
private fun LazyGridScope.stateItem(content: @Composable () -> Unit) {
    item(key = STATE_KEY, span = { GridItemSpan(maxLineSpan) }, contentType = STATE_TYPE) {
        Box(Modifier.bleed(MintMetrics.Gutter)) { content() }
    }
}

/**
 * Tells a click that ends a long press from a plain one. A feed pins on a long press, and the same touch still ends in a click when
 * the finger lifts, which must not also select the feed.
 */
internal class LongPressGuard {
    private var longPressed = false

    /** A new touch began. */
    fun pressStarted() {
        longPressed = false
    }

    /** The touch has been held long enough. */
    fun longPressed() {
        longPressed = true
    }

    /** Whether the click that ends this touch should go ahead. False once after a long press, true otherwise. */
    fun allowsClick(): Boolean {
        if (!longPressed) return true
        longPressed = false
        return false
    }
}

/**
 * A source's page in the shape of a grid: the header of the tab, the row of feeds when the source declares them and nothing narrows the
 * catalog, for a feed opened in full its name with the way back to the rows, and then what [body] says: the titles as covers with the
 * footer under them, or the words of the state that replaces them. The grid asks for the next page as the reader nears its end.
 * Columns come from [ColumnRules], so the same window gives the same columns on every platform.
 */
@Composable
internal fun SourceGridPage(
    state: SourceBrowseUiState,
    body: SourceBrowseBody,
    onEvent: (SourceBrowseEvent) -> Unit,
    frame: BrowseFrame,
    context: TitleCellContext,
    modifier: Modifier = Modifier,
) {
    val gridState = frame.gridState
    val ready = state.availability == BrowseAvailability.Ready
    val feedRow = ready && state.showsFeedRow
    val seeAll = ready && state.seeAll
    val leading = 1 + (if (feedRow) 1 else 0) + (if (seeAll) 1 else 0)
    val onRetry: () -> Unit = remember(onEvent) { { onEvent(SourceBrowseEvent.ContinueLoading) } }
    val onSelectFeed: (String) -> Unit = remember(onEvent) { { id -> onEvent(SourceBrowseEvent.SelectFeed(id)) } }
    val onTogglePin: (String) -> Unit = remember(onEvent) { { id -> onEvent(SourceBrowseEvent.TogglePinFeed(id)) } }
    val feedName =
        remember(state.feeds, state.selectedFeedId) {
            state.feeds
                .firstOrNull { it.id == state.selectedFeedId }
                ?.name
                .orEmpty()
        }
    LoadMoreEffect(
        cardCount = state.items.size,
        leadingItems = leading,
        lastVisibleItemIndex = {
            gridState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index ?: -1
        },
        onLoadMore = { onEvent(SourceBrowseEvent.LoadMore) },
    )
    BoxWithConstraints(modifier.fillMaxSize()) {
        val windowDp = maxWidth.value.toDouble()
        val columns =
            remember(maxWidth, state.marks.gridScale) {
                ColumnRules.columnsOf((maxWidth - MintMetrics.Gutter * 2).value.toDouble(), windowDp, state.marks.gridScale.toDouble())
            }
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize().testTag(BrowseTags.GRID),
            state = gridState,
            contentPadding =
                PaddingValues(
                    start = MintMetrics.Gutter,
                    end = MintMetrics.Gutter,
                    bottom = frame.bottomInset + GridRecipes.BOTTOM_PADDING_DP.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(GridRecipes.GAP_DOWN_DP.dp),
            horizontalArrangement = Arrangement.spacedBy(GridRecipes.GAP_ACROSS_DP.dp),
        ) {
            item(key = HEADER_KEY, span = { GridItemSpan(maxLineSpan) }, contentType = HEADER_CONTENT_TYPE) {
                Column(Modifier.bleed(MintMetrics.Gutter)) { frame.header() }
            }
            if (feedRow) {
                item(key = FEED_ROW_KEY, span = { GridItemSpan(maxLineSpan) }, contentType = FEED_ROW_TYPE) {
                    FeedRow(state.feeds, state.selectedFeedId, onSelectFeed, onTogglePin, Modifier.bleed(MintMetrics.Gutter))
                }
            }
            if (seeAll) {
                item(key = SEE_ALL_KEY, span = { GridItemSpan(maxLineSpan) }, contentType = SEE_ALL_TYPE) {
                    SeeAllHeader(feedName) { onEvent(SourceBrowseEvent.CloseSeeAll) }
                }
            }
            when (body) {
                SourceBrowseBody.Loading -> {
                    stateItem { LoadingStrip(frame.animate) }
                }

                is SourceBrowseBody.Unavailable -> {
                    stateItem { SourceUnavailable(body.availability) }
                }

                is SourceBrowseBody.Failed -> {
                    stateItem { SourceFailed(body.error, onRetry, context.actions.onVerify) }
                }

                is SourceBrowseBody.Empty -> {
                    stateItem { SourceEmpty(body.reason, onRetry) }
                }

                is SourceBrowseBody.Grid -> {
                    itemsIndexed(state.items, key = { _, card -> card.mangaId }, contentType = { _, _ -> TITLE_TYPE }) { index, card ->
                        val rise = Modifier.fadeUp(frame.entrances, "title:${card.mangaId}", index.coerceAtMost(columns * 2), frame.animate)
                        TitleCell(card, context, rise)
                    }
                    if (body.footer != GridFooter.None) {
                        item(key = FOOTER_KEY, span = { GridItemSpan(maxLineSpan) }, contentType = FOOTER_TYPE) {
                            LibraryFooterContent(body.footer.asLibraryFooter(), onRetry)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The feeds a source declares as a row of mono tabs, the pinned ones first (the holder orders them). A tap selects a feed and a long
 * press pins or unpins it; a pinned feed wears an accent dot. A screen reader gets the pin as an action of the tab.
 */
@Composable
internal fun FeedRow(
    feeds: List<FeedChip>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val guard = remember { LongPressGuard() }
    val pin by rememberUpdatedState(onTogglePin)
    val accent = LocalMintAccent.current
    val timeoutMs = LocalViewConfiguration.current.longPressTimeoutMillis
    val pinWords = stringResource(Res.string.browse_pin_feed)
    val unpinWords = stringResource(Res.string.browse_unpin_feed)
    val selected = feeds.firstOrNull { it.id == selectedId } ?: feeds.first()
    MonoTabs(
        options = feeds,
        selected = selected,
        label = { feed -> feed.name },
        onSelect = { feed -> if (guard.allowsClick()) onSelect(feed.id) },
        modifier = modifier.padding(horizontal = MintMetrics.Gutter).testTag(BrowseTags.FEED_ROW),
        scrollable = true,
        tabModifier = { feed ->
            Modifier
                .testTag(BrowseTags.feed(feed.id))
                .pointerInput(feed.id, timeoutMs) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        guard.pressStarted()
                        // The wait ends at once on a lift, a cancel or a scroll; only a held touch runs out the clock.
                        val ended =
                            withTimeoutOrNull(timeoutMs) {
                                waitForUpOrCancellation()
                                true
                            }
                        if (ended == null) {
                            guard.longPressed()
                            pin(feed.id)
                        }
                    }
                }.semantics {
                    customActions =
                        listOf(
                            CustomAccessibilityAction(if (feed.pinned) unpinWords else pinWords) {
                                pin(feed.id)
                                true
                            },
                        )
                }.drawBehind {
                    if (feed.pinned) {
                        drawCircle(
                            accent,
                            PIN_DOT_RADIUS_DP.dp.toPx(),
                            Offset(size.width - PIN_DOT_RADIUS_DP.dp.toPx(), PIN_DOT_TOP_DP.dp.toPx()),
                        )
                    }
                }
        },
    )
}

/** The name of a feed opened in full, with the way back to the rows. */
@Composable
private fun SeeAllHeader(
    feedName: String,
    onBack: () -> Unit,
) {
    val fonts = LocalMintFonts.current
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row {
            MintTextAction(
                text = stringResource(Res.string.browse_see_all_back),
                onClick = onBack,
                modifier = Modifier.testTag(BrowseTags.SEE_ALL_BACK),
                tone = MintTone.Dim,
            )
        }
        BasicText(
            feedName,
            Modifier.semantics { heading() },
            style = MintType.title(fonts).copy(fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold),
            maxLines = 2,
        )
    }
}
