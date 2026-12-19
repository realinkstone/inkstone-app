package moe.boundless.ui.app.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.common.AdaptiveGrid
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.CardProgressStyle
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.PosterBadgeKind
import moe.boundless.feature.library.CardInfo
import moe.boundless.feature.library.LibraryCard
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryLook
import moe.boundless.feature.library.LibrarySelection
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.LocalLibraryCard
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.library_badge_downloaded
import moe.boundless.ui.app.resources.library_badge_new
import moe.boundless.ui.app.resources.library_badge_score
import moe.boundless.ui.app.resources.library_badge_unread
import moe.boundless.ui.app.resources.library_cell_open
import moe.boundless.ui.app.resources.library_cell_reveal
import moe.boundless.ui.app.resources.library_cell_select
import moe.boundless.ui.app.resources.library_cell_toggle
import moe.boundless.ui.app.resources.library_chapter_count
import moe.boundless.ui.app.resources.library_cover_hidden
import moe.boundless.ui.app.resources.library_hidden_tag
import moe.boundless.ui.app.resources.library_pin_tag
import moe.boundless.ui.app.resources.library_pinned
import moe.boundless.ui.app.resources.library_rating_mature
import moe.boundless.ui.app.resources.library_rating_restricted
import moe.boundless.ui.app.resources.library_readout_left_word
import moe.boundless.ui.mint.AccentDot
import moe.boundless.ui.mint.CoverTag
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintCheck
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintRing
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.mintCaps
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The content type of every card and row, so the lazy lists reuse their composition work. */
internal const val CARD_CONTENT_TYPE = "card"
private const val FOOTER_CONTENT_TYPE = "footer"

/** The key of the footer item. An Int never equals the string key of a card, so the footer clashes with nothing a title can be. */
private const val FOOTER_KEY: Int = -1

/** The corners of a cover. */
internal val CoverShape = RoundedCornerShape(3.dp)

/** The gaps of the grid and the numbers of the marks on a cover. */
internal object GridRecipes {
    const val GAP_ACROSS_DP = 12
    const val GAP_DOWN_DP = 18
    const val GAP_DOWN_COMPACT_DP = 12
    const val COVER_ASPECT = 2f / 3f
    const val CORNER_INSET_DP = 6
    const val CORNER_GAP_DP = 3
    const val RING_DP = 32
    const val RING_RIDE_DP = 22
    const val BAR_DP = 3
    const val SELECTED_RULE_DP = 2
    const val SELECTED_SCRIM_ALPHA = 0.28f
    const val BOTTOM_PADDING_DP = 24
}

/** The callbacks a list of covers sends to, built once for an `onEvent` and a selection mode. */
private class CellCallbacks(
    val onTap: (LibraryCard) -> Unit,
    val onLongPress: (LibraryCard) -> Unit,
    val onRetry: () -> Unit,
    val onLoadMore: () -> Unit,
)

@Composable
private fun rememberCellCallbacks(
    onEvent: (LibraryEvent) -> Unit,
    selecting: Boolean,
): CellCallbacks =
    remember(onEvent, selecting) {
        CellCallbacks(
            onTap = { card -> onEvent(TapRules.tap(card, selecting)) },
            onLongPress = { card -> onEvent(TapRules.longPress(card)) },
            onRetry = { onEvent(LibraryEvent.Retry) },
            onLoadMore = { onEvent(LibraryEvent.LoadMore) },
        )
    }

/**
 * The grid modes: a lazy grid keyed by the card's key, with the Continue row and the footer as full width items. Columns come from the
 * density and the width of the window. The grid asks for the next page through the shared near end rule as the reader scrolls, and
 * also when a page does not fill the window. [bottomInset] keeps the last row clear of the bar at the foot of the app.
 */
@Composable
internal fun LibraryGrid(
    cards: List<LibraryCard>,
    look: LibraryLook,
    selection: LibrarySelection,
    leading: LibraryLeading,
    footer: LibraryFooter,
    onEvent: (LibraryEvent) -> Unit,
    gridState: LazyGridState,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
    focusFirst: FocusRequester? = null,
    dragSelect: Boolean = false,
) {
    val callbacks = rememberCellCallbacks(onEvent, selection.active)
    val drag = rememberDragSelect(dragSelect, selection, onEvent) { gridState.cardAt(it) }
    val compact = look.displayMode == LibraryDisplayMode.CompactGrid
    LoadMoreEffect(
        cardCount = cards.size,
        leadingItems = leading.count,
        lastVisibleItemIndex = {
            gridState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index ?: -1
        },
        onLoadMore = callbacks.onLoadMore,
    )
    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns =
            remember(maxWidth, look.density) {
                val available = (maxWidth - MintMetrics.Gutter * 2).value.toDouble()
                val widest = LibraryDensityRules.maxTileWidthDp(look.density, maxWidth.value.toDouble())
                AdaptiveGrid.columnCount(available, widest, GridRecipes.GAP_ACROSS_DP.toDouble())
            }
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize().then(drag).testTag(LibraryTags.GRID),
            state = gridState,
            contentPadding =
                PaddingValues(
                    start = MintMetrics.Gutter,
                    end = MintMetrics.Gutter,
                    top = if (leading.header == null) 12.dp else 0.dp,
                    bottom = bottomInset + GridRecipes.BOTTOM_PADDING_DP.dp,
                ),
            verticalArrangement = Arrangement.spacedBy((if (compact) GridRecipes.GAP_DOWN_COMPACT_DP else GridRecipes.GAP_DOWN_DP).dp),
            horizontalArrangement = Arrangement.spacedBy(GridRecipes.GAP_ACROSS_DP.dp),
        ) {
            leading.header?.let { header ->
                item(key = HEADER_ITEM_KEY, span = { GridItemSpan(maxLineSpan) }, contentType = HEADER_CONTENT_TYPE) {
                    Box(Modifier.bleed(MintMetrics.Gutter)) { header() }
                }
            }
            leading.shelves?.let { shelves ->
                item(key = SHELVES_ITEM_KEY, span = { GridItemSpan(maxLineSpan) }, contentType = SHELVES_CONTENT_TYPE) {
                    Box(Modifier.bleed(MintMetrics.Gutter)) { shelves() }
                }
            }
            itemsIndexed(cards, key = { _, card -> card.key }, contentType = { _, _ -> CARD_CONTENT_TYPE }) { index, card ->
                LibraryGridCell(
                    card = card,
                    look = look,
                    compact = compact,
                    selecting = selection.active,
                    selected = card.key in selection.keys,
                    onTap = callbacks.onTap,
                    onLongPress = callbacks.onLongPress,
                    focus = if (index == 0) focusFirst else null,
                )
            }
            if (footer != LibraryFooter.None) {
                item(key = FOOTER_KEY, span = { GridItemSpan(maxLineSpan) }, contentType = FOOTER_CONTENT_TYPE) {
                    LibraryFooterContent(footer = footer, onRetry = callbacks.onRetry)
                }
            }
        }
    }
}

/** The two list modes: the same cards as rows in a lazy column, keyed the same way, a hairline between them. */
@Composable
internal fun LibraryList(
    cards: List<LibraryCard>,
    look: LibraryLook,
    selection: LibrarySelection,
    leading: LibraryLeading,
    footer: LibraryFooter,
    onEvent: (LibraryEvent) -> Unit,
    listState: LazyListState,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
    focusFirst: FocusRequester? = null,
    dragSelect: Boolean = false,
) {
    val callbacks = rememberCellCallbacks(onEvent, selection.active)
    val drag = rememberDragSelect(dragSelect, selection, onEvent) { listState.cardAt(it) }
    val detailed = look.displayMode == LibraryDisplayMode.DetailedList
    LoadMoreEffect(
        cardCount = cards.size,
        leadingItems = leading.count,
        lastVisibleItemIndex = {
            listState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index ?: -1
        },
        onLoadMore = callbacks.onLoadMore,
    )
    LazyColumn(
        modifier = modifier.fillMaxSize().then(drag).testTag(LibraryTags.LIST),
        state = listState,
        contentPadding =
            PaddingValues(top = if (leading.header == null) 4.dp else 0.dp, bottom = bottomInset + GridRecipes.BOTTOM_PADDING_DP.dp),
    ) {
        leading.header?.let { header -> item(key = HEADER_ITEM_KEY, contentType = HEADER_CONTENT_TYPE) { header() } }
        leading.shelves?.let { shelves -> item(key = SHELVES_ITEM_KEY, contentType = SHELVES_CONTENT_TYPE) { shelves() } }
        itemsIndexed(cards, key = { _, card -> card.key }, contentType = { _, _ -> CARD_CONTENT_TYPE }) { index, card ->
            LibraryListRow(
                card = card,
                look = look,
                detailed = detailed,
                selecting = selection.active,
                selected = card.key in selection.keys,
                onTap = callbacks.onTap,
                onLongPress = callbacks.onLongPress,
                focus = if (index == 0) focusFirst else null,
            )
        }
        if (footer != LibraryFooter.None) {
            item(key = FOOTER_KEY, contentType = FOOTER_CONTENT_TYPE) {
                LibraryFooterContent(footer = footer, onRetry = callbacks.onRetry)
            }
        }
    }
}

/** The modifier that picks titles as a pointer drags across them, or nothing when the host has no mouse for it. */
@Composable
private fun rememberDragSelect(
    enabled: Boolean,
    selection: LibrarySelection,
    onEvent: (LibraryEvent) -> Unit,
    cardAt: (Offset) -> String?,
): Modifier {
    val picked by rememberUpdatedState(selection)
    val send by rememberUpdatedState(onEvent)
    val find by rememberUpdatedState(cardAt)
    return if (enabled) {
        Modifier.dragSelect(
            cardAt = { find(it) },
            isSelected = { it in picked.keys },
            onPick = { send(LibraryEvent.StartSelection(it)) },
        )
    } else {
        Modifier
    }
}

/** What a tap on a cell does, in words, for a screen reader. */
@Composable
private fun clickLabel(
    card: LibraryCard,
    selecting: Boolean,
): String =
    stringResource(
        when {
            selecting -> Res.string.library_cell_toggle
            card.coverBlurred -> Res.string.library_cell_reveal
            else -> Res.string.library_cell_open
        },
    )

/**
 * One cover of the grid: the cover with its marks, and under it the title on two lines and the source in mono. [compact] keeps the title
 * and drops the source and the extra line, for the tightest grid; a title never sits over the art. A tap and a long press go to the
 * hoisted [onTap] and [onLongPress] with the card, so the cell allocates nothing per item beyond its own click handlers; what they send
 * is [TapRules].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryGridCell(
    card: LibraryCard,
    look: LibraryLook,
    compact: Boolean,
    selecting: Boolean,
    selected: Boolean,
    onTap: (LibraryCard) -> Unit,
    onLongPress: (LibraryCard) -> Unit,
    modifier: Modifier = Modifier,
    focus: FocusRequester? = null,
) {
    val cover = LocalCover.current
    val wrap = LocalLibraryCard.current
    val menu = rememberCardMenu(card, selecting, selected)
    val clickLabel = clickLabel(card, selecting)
    val longClickLabel = stringResource(Res.string.library_cell_select)
    val info = if (look.showExtraCardInfo && !compact) CardInfo.of(card)?.let { cardInfoText(it) } else null
    wrap(card, menu) {
        Column(
            modifier
                .fillMaxWidth()
                .testTag(LibraryTags.card(card.key))
                .focusRing(focus)
                .combinedClickable(
                    onClickLabel = clickLabel,
                    onLongClickLabel = longClickLabel,
                    onClick = { onTap(card) },
                    onLongClick = { onLongPress(card) },
                ).semantics(mergeDescendants = true) { if (selecting) this.selected = selected },
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(GridRecipes.COVER_ASPECT)
                    .clip(CoverShape)
                    .background(MintColors.Surface),
            ) {
                cover(card.cover, card.coverBlurred, Modifier.fillMaxSize())
                CoverBadges(card = card, look = look, selecting = selecting, selected = selected)
                if (selected) PickedFrame()
            }
            CellCaption(title = card.title, source = if (compact) null else card.sourceLabel, info = info)
        }
    }
}

/** The mark of a picked cover: a dimmed cover and a rule in the accent around it. */
@Composable
private fun BoxScope.PickedFrame() {
    Box(Modifier.matchParentSize().background(MintColors.Page.copy(alpha = GridRecipes.SELECTED_SCRIM_ALPHA)))
    Box(Modifier.matchParentSize().border(GridRecipes.SELECTED_RULE_DP.dp, LocalMintAccent.current, CoverShape))
}

@Composable
internal fun CellCaption(
    title: String,
    source: String?,
    info: String?,
) {
    val fonts = LocalMintFonts.current
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        BasicText(
            title,
            style = MintType.title(fonts).copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.ExtraBold),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!source.isNullOrEmpty()) CaptionMono(source)
        if (info != null) CaptionMono(info, color = MintColors.Body)
    }
}

/** The mark on a cover the content settings hide: the picture under it is already unreadable, this says why. */
@Composable
internal fun HiddenCoverMark(modifier: Modifier = Modifier) {
    val description = stringResource(Res.string.library_cover_hidden)
    CoverTag(stringResource(Res.string.library_hidden_tag), modifier.semantics { contentDescription = description })
}

/** One mark of a cover and the corner it sits in. */
@Immutable
internal class CornerItem(
    val corner: ChipCorner,
    val content: @Composable () -> Unit,
)

@Composable
internal fun ratingWords(rating: ContentRating): String? =
    when (rating) {
        ContentRating.Mature -> stringResource(Res.string.library_rating_mature)
        ContentRating.Restricted -> stringResource(Res.string.library_rating_restricted)
        ContentRating.Unknown -> null
    }

/**
 * Everything drawn over a cover: each mark in the corner Card Badges gives it (the table of the design until the reader moves one),
 * the check at the top end while selecting, the progress words at the bottom start, a thin progress bar along the bottom edge or a
 * ring over it, and a word in the middle of a hidden cover. Flat tags on the page colour, no glass. A compact cover lifts its bottom
 * corners by [bottomBand], the height its title takes, so no mark sits on the words.
 */
@Composable
internal fun BoxScope.CoverBadges(
    card: LibraryCard,
    look: LibraryLook,
    selecting: Boolean,
    selected: Boolean,
    bottomBand: Dp = 0.dp,
) {
    val badges = look.badges
    val rating = CoverBadgeRules.ratingOf(card, badges)?.let { ratingWords(it) }
    val status = CoverBadgeRules.statusOf(card, badges)?.takeIf { it != MangaStatus.Unknown }
    val statusWords = status?.let { stringResource(it.filterLabelRes()) }
    val counts = CoverBadgeRules.countBadgesOf(card, badges)
    val downloaded = CoverBadgeRules.downloadedOf(card, badges)
    val score = CoverBadgeRules.scoreOf(card, badges)
    val source = CoverBadgeRules.sourceOf(card, badges)
    val readoutOn = look.progressReadout != LibraryProgressReadout.None
    val progress = ProgressReadouts.of(card)
    val ring = progress != null && readoutOn && look.progressStyle == CardProgressStyle.CircularBadge
    val bar = progress != null && !ring && (readoutOn || progress.permille > 0)
    val lift = CornerPlan.bottomLiftDp(bar, bottomBand.value).dp
    val left = stringResource(Res.string.library_readout_left_word)
    val pinnedWords = stringResource(Res.string.library_pinned)
    val pinTag = stringResource(Res.string.library_pin_tag)
    val items = mutableListOf<CornerItem>()
    if (statusWords != null) {
        items += CornerItem(CornerPlan.cornerOf(PosterBadgeKind.ReadingStatus, badges)) { CoverTag(statusWords) }
    }
    if (rating != null) {
        items += CornerItem(CornerPlan.cornerOf(PosterBadgeKind.ContentRating, badges)) { CoverTag(rating) }
    }
    if (card.pinned) {
        items +=
            CornerItem(CornerPlan.cornerOf(PosterBadgeKind.Pinned, badges)) {
                CoverTag(pinTag, Modifier.semantics { contentDescription = pinnedWords })
            }
    }
    if (selecting) items += CornerItem(CornerPlan.selection) { MintCheck(picked = selected) }
    if (downloaded != null) {
        val words = pluralStringResource(Res.plurals.library_badge_downloaded, downloaded, downloaded)
        items +=
            CornerItem(CornerPlan.cornerOf(PosterBadgeKind.DownloadedCount, badges)) {
                CoverTag("↓" + CoverBadgeRules.downloadedText(downloaded), Modifier.semantics { contentDescription = words })
            }
    }
    for (count in counts) {
        val words =
            when (count) {
                is CountBadge.New -> pluralStringResource(Res.plurals.library_badge_new, count.count, count.count)
                is CountBadge.Unread -> pluralStringResource(Res.plurals.library_badge_unread, count.count, count.count)
            }
        items +=
            CornerItem(CornerPlan.cornerOf(count.kind, badges)) {
                CoverTag(CoverBadgeRules.text(count), Modifier.semantics { contentDescription = words }, accent = count is CountBadge.New)
            }
    }
    if (score != null) {
        val words = stringResource(Res.string.library_badge_score, score)
        items +=
            CornerItem(CornerPlan.cornerOf(PosterBadgeKind.TrackerScore, badges)) {
                CoverTag(score, Modifier.semantics { contentDescription = words })
            }
    }
    if (source != null) items += CornerItem(CornerPlan.cornerOf(PosterBadgeKind.Source, badges)) { CoverTag(source) }
    if (bar) {
        ProgressReadouts.label(progress, look.progressReadout, short = false)?.let { label ->
            items += CornerItem(CornerPlan.readout) { CoverTag(label.text(left)) }
        }
    }
    if (card.coverBlurred) HiddenCoverMark(Modifier.align(Alignment.Center))
    CornerStacks(items, lift, Modifier.matchParentSize())
    if (bar) {
        MintProgressBar(progress.fraction, Modifier.align(Alignment.BottomCenter), height = GridRecipes.BAR_DP.dp, overCover = true)
    }
    if (ring) {
        val shown =
            listOfNotNull(
                PosterBadgeKind.ReadingStatus.takeIf { statusWords != null },
                PosterBadgeKind.ContentRating.takeIf { rating != null },
                PosterBadgeKind.Pinned.takeIf { card.pinned },
                PosterBadgeKind.DownloadedCount.takeIf { downloaded != null },
                PosterBadgeKind.TrackerScore.takeIf { score != null },
                PosterBadgeKind.Source.takeIf { source != null },
            ) + counts.map { it.kind }
        val ride = if (CornerPlan.hasBottomChips(shown, badges)) GridRecipes.RING_RIDE_DP.dp else 0.dp
        val label = ProgressReadouts.label(progress, look.progressReadout, short = true)
        MintRing(
            progress.fraction,
            Modifier.align(Alignment.BottomCenter).padding(bottom = GridRecipes.CORNER_INSET_DP.dp + lift + ride),
            size = GridRecipes.RING_DP.dp,
            label = label?.text(left),
            overCover = true,
        )
    }
}

/** The marks of a cover in their four corners. A top corner stacks downward, a bottom one upward, the first mark nearest the corner. */
@Composable
internal fun CornerStacks(
    items: List<CornerItem>,
    lift: Dp,
    modifier: Modifier,
) {
    Box(modifier.padding(GridRecipes.CORNER_INSET_DP.dp)) {
        for (corner in ChipCorner.entries) {
            val here = items.filter { it.corner == corner }
            if (here.isEmpty()) continue
            val atStart = corner == ChipCorner.TopStart || corner == ChipCorner.BottomStart
            Column(
                Modifier
                    .align(
                        when (corner) {
                            ChipCorner.TopStart -> Alignment.TopStart
                            ChipCorner.TopEnd -> Alignment.TopEnd
                            ChipCorner.BottomStart -> Alignment.BottomStart
                            ChipCorner.BottomEnd -> Alignment.BottomEnd
                        },
                    ).padding(bottom = if (corner.isTop) 0.dp else lift),
                verticalArrangement = Arrangement.spacedBy(GridRecipes.CORNER_GAP_DP.dp),
                horizontalAlignment = if (atStart) Alignment.Start else Alignment.End,
            ) {
                for (item in if (corner.isTop) here else here.asReversed()) item.content()
            }
        }
    }
}

/**
 * One row of the two list modes: the cover, the title and the source, the count tag at the end, a hairline under it. The detailed
 * list has a larger cover, the status and rating, the episode count and the progress. A tap and a long press go to the hoisted
 * callbacks with the card ([TapRules] says what they send). A picked row sits on the raised surface.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryListRow(
    card: LibraryCard,
    look: LibraryLook,
    detailed: Boolean,
    selecting: Boolean,
    selected: Boolean,
    onTap: (LibraryCard) -> Unit,
    onLongPress: (LibraryCard) -> Unit,
    modifier: Modifier = Modifier,
    focus: FocusRequester? = null,
) {
    val wrap = LocalLibraryCard.current
    val menu = rememberCardMenu(card, selecting, selected)
    val clickLabel = clickLabel(card, selecting)
    val longClickLabel = stringResource(Res.string.library_cell_select)
    wrap(card, menu) {
        Column(
            modifier
                .fillMaxWidth()
                .testTag(LibraryTags.card(card.key))
                .semantics(mergeDescendants = true) { if (selecting) this.selected = selected },
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (selected) MintColors.Raised else Color.Transparent)
                    .focusRing(focus)
                    .combinedClickable(
                        onClickLabel = clickLabel,
                        onLongClickLabel = longClickLabel,
                        onClick = { onTap(card) },
                        onLongClick = { onLongPress(card) },
                    ).padding(horizontal = MintMetrics.Gutter, vertical = ListRowRecipes.paddingDp(detailed).dp),
                horizontalArrangement = Arrangement.spacedBy(ListRowRecipes.COVER_GAP_DP.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selecting) MintCheck(picked = selected)
                RowCover(card = card, width = ListRowRecipes.coverDp(detailed).dp)
                if (detailed) {
                    DetailedBody(card = card, look = look, modifier = Modifier.weight(1f))
                } else {
                    RowText(card = card, look = look, detailed = false, modifier = Modifier.weight(1f))
                    RowTrailing(card = card, look = look, detailed = false)
                }
            }
            Hairline(Modifier.padding(start = MintMetrics.Gutter))
        }
    }
}

@Composable
private fun RowCover(
    card: LibraryCard,
    width: Dp,
) {
    val cover = LocalCover.current
    Box(
        Modifier
            .width(width)
            .aspectRatio(GridRecipes.COVER_ASPECT)
            .clip(CoverShape)
            .background(MintColors.Surface),
    ) {
        cover(card.cover, card.coverBlurred, Modifier.fillMaxSize())
        if (card.coverBlurred) HiddenCoverMark(Modifier.align(Alignment.Center))
    }
}

@Composable
private fun RowText(
    card: LibraryCard,
    look: LibraryLook,
    detailed: Boolean,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) { RowTitles(card = card, look = look, detailed = detailed) }
}

/**
 * The body of a detailed row, as tall as its cover: the name and the facts stand at the top with the count tags at the end of that
 * line, and the progress runs the whole width at the foot.
 */
@Composable
private fun DetailedBody(
    card: LibraryCard,
    look: LibraryLook,
    modifier: Modifier,
) {
    Column(
        modifier.height((ListRowRecipes.DETAILED_COVER_DP / GridRecipes.COVER_ASPECT).dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RowTitles(card = card, look = look, detailed = true)
            }
            RowTrailing(card = card, look = look, detailed = true)
        }
        ProgressLine(card)
    }
}

/** The lines of a row that name the title: the name with its pin, the source and, in the detailed list, the facts. */
@Composable
private fun RowTitles(
    card: LibraryCard,
    look: LibraryLook,
    detailed: Boolean,
) {
    val fonts = LocalMintFonts.current
    val pinned = stringResource(Res.string.library_pinned)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        if (card.pinned) AccentDot(Modifier.semantics { contentDescription = pinned })
        BasicText(
            card.title,
            style =
                MintType.title(fonts).copy(
                    fontSize = ListRowRecipes.TITLE_SP.sp,
                    lineHeight = ListRowRecipes.TITLE_LINE_SP.sp,
                    fontWeight = FontWeight.ExtraBold,
                ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    CaptionMono(card.sourceLabel)
    if (detailed) FactsLine(card = card, look = look)
}

/** The second line of a detailed row: status, rating and the episode count. */
@Composable
private fun FactsLine(
    card: LibraryCard,
    look: LibraryLook,
) {
    val rating = CoverBadgeRules.ratingOf(card, look.badges)?.let { ratingWords(it) }
    val status = CoverBadgeRules.statusOf(card, look.badges)?.takeIf { it != MangaStatus.Unknown }
    val known = card.knownChapters?.takeIf { it > 0 }
    val statusWords = status?.let { stringResource(it.filterLabelRes()) }
    val countWords = known?.let { pluralStringResource(Res.plurals.library_chapter_count, it, it) }
    val line = CardInfoText.join(statusWords, rating, countWords)
    if (line.isNotEmpty()) CaptionMono(line, color = MintColors.Body)
}

/** The foot of a detailed row: the episodes watched and the percent, over the progress line. Nothing for a title with no progress. */
@Composable
private fun ProgressLine(card: LibraryCard) {
    val progress = ProgressReadouts.of(card) ?: return
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            CaptionMono("${progress.read}/${progress.known}", color = MintColors.Bone)
            CaptionMono("${progress.percentRead}%")
        }
        MintProgressBar(progress.fraction)
    }
}

/** The end of a row: the count tags and, in the plain list, the progress ring with its readout. */
@Composable
private fun RowTrailing(
    card: LibraryCard,
    look: LibraryLook,
    detailed: Boolean,
) {
    val count = CoverBadgeRules.countBadgeOf(card, look.badges)
    val downloaded = CoverBadgeRules.downloadedOf(card, look.badges)
    val progress = if (look.progressReadout == LibraryProgressReadout.None || detailed) null else ProgressReadouts.of(card)
    if (count == null && downloaded == null && progress == null) return
    val left = stringResource(Res.string.library_readout_left_word)
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (count != null) {
            val words =
                when (count) {
                    is CountBadge.New -> pluralStringResource(Res.plurals.library_badge_new, count.count, count.count)
                    is CountBadge.Unread -> pluralStringResource(Res.plurals.library_badge_unread, count.count, count.count)
                }
            RowTag(CoverBadgeRules.text(count), words, accent = count is CountBadge.New)
        }
        if (downloaded != null) {
            val words = pluralStringResource(Res.plurals.library_badge_downloaded, downloaded, downloaded)
            RowTag("↓" + CoverBadgeRules.downloadedText(downloaded), words)
        }
        if (progress != null) {
            MintRing(progress.fraction, size = ListRowRecipes.RING_DP.dp)
            ProgressReadouts.label(progress, look.progressReadout, short = false)?.let { label ->
                CaptionMono(label.text(left))
            }
        }
    }
}

/** A tag at the end of a row: mono words in a hairline frame, or the words alone in the accent for what is new. It reads [description]. */
@Composable
internal fun RowTag(
    text: String,
    description: String,
    accent: Boolean = false,
) {
    val accentColor = LocalMintAccent.current
    val color = if (accent) accentColor else MintColors.Bone
    val shape = RoundedCornerShape(2.dp)
    BasicText(
        text.mintCaps(),
        Modifier
            .then(if (accent) Modifier else Modifier.border(MintMetrics.Hairline, MintColors.Line, shape))
            .padding(horizontal = 5.dp, vertical = 2.dp)
            .semantics { contentDescription = description },
        style =
            MintType.label(LocalMintFonts.current).copy(
                color = color,
                fontSize = if (accent) 12.sp else 10.5.sp,
                lineHeight = 14.sp,
            ),
        maxLines = 1,
    )
}
