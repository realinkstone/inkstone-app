package moe.boundless.ui.app.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import moe.boundless.feature.browse.FeedSection
import moe.boundless.feature.browse.LetterGroup
import moe.boundless.feature.browse.RailModule
import moe.boundless.feature.browse.SectionPhase
import moe.boundless.feature.browse.TitleCard
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.LocalLogo
import moe.boundless.ui.app.library.CaptionMono
import moe.boundless.ui.app.library.CellCaption
import moe.boundless.ui.app.library.CoverShape
import moe.boundless.ui.app.library.GridRecipes
import moe.boundless.ui.app.library.HiddenCoverMark
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.browse_rail_back
import moe.boundless.ui.app.resources.browse_rail_forward
import moe.boundless.ui.app.resources.browse_section_empty
import moe.boundless.ui.app.resources.browse_section_failed
import moe.boundless.ui.app.resources.browse_section_retry
import moe.boundless.ui.app.resources.browse_see_all
import moe.boundless.ui.app.resources.browse_see_all_description
import moe.boundless.ui.mint.AccentDot
import moe.boundless.ui.mint.Arrow
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMarkButton
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintNumeral
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.PageEdge
import moe.boundless.ui.mint.fadeToPage
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private const val POSTER_TYPE = "poster"
private const val LEDGER_TYPE = "ledger"
private const val PLATE_TYPE = "plate"
private const val LANDSCAPE_TYPE = "landscape"
private const val SKELETON_COUNT = 4
private const val SKELETON_ALPHA = 0.5f

/** How far an arrow of a rail scrolls it: most of what is in view. */
private const val ARROW_SCROLL_FRACTION = 0.8f

/** The room a plate holds under its cover for the words, and how far its cover stands in the floor. */
private const val PLATE_CAPTION_DP = 66
private const val PLATE_LIP_DP = 14

/** The room the words of a sheet cell hold under its cover: one line of title, one of caption. */
private const val SHEET_CAPTION_DP = 40
private const val SPINE_WIDTH_DP = 44

/** The numbers of a rail that depend on the width of the window it is in. */
@Immutable
internal class RailGeometry(
    val windowDp: Float,
    capDp: Float = BrowseRecipes.CONTENT_MAX_DP,
) {
    /** The width of a poster. */
    val poster: Dp = BrowseRecipes.posterWidthDp(windowDp, capDp).dp

    /** The space at the sides of a rail and its header: the page's gutter at every width, where the headline and tabs start. */
    val side: Dp = MintMetrics.Gutter

    /** The width of a column of the ledger. */
    val ledgerColumn: Dp = BrowseRecipes.ledgerColumnDp(windowDp, capDp).dp
}

/** The title of a rail with See all at its end. A screen reader hears "See all of" and the name. */
@Composable
internal fun RailHeader(
    title: String,
    feedId: String,
    onSeeAll: (String) -> Unit,
    geometry: RailGeometry,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    val description = stringResource(Res.string.browse_see_all_description, title)
    Row(
        modifier.fillMaxWidth().padding(start = geometry.side, end = geometry.side - SEE_ALL_BLEED),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            title,
            Modifier.weight(1f).semantics { heading() },
            style = MintType.title(fonts).copy(fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        MintTextAction(
            text = stringResource(Res.string.browse_see_all),
            onClick = { onSeeAll(feedId) },
            modifier = Modifier.testTag(BrowseTags.seeAll(feedId)),
            tone = MintTone.Dim,
            description = description,
        )
    }
}

private val SEE_ALL_BLEED = 6.dp

/**
 * What a rail's arrows ask of the list under them, whether it is a row or a grid. Each is read when it is needed and not before, so a
 * rail does not redraw its words on every frame of a scroll.
 */
internal class RailScroll(
    val canBack: () -> Boolean,
    val canForward: () -> Boolean,
    val viewportPx: () -> Int,
    val scrollBy: suspend (Float) -> Unit,
)

@Composable
internal fun rememberRailScroll(state: LazyListState): RailScroll =
    remember(state) {
        RailScroll(
            canBack = { state.canScrollBackward },
            canForward = { state.canScrollForward },
            viewportPx = { state.layoutInfo.viewportSize.width },
            scrollBy = { delta -> state.animateScrollBy(delta) },
        )
    }

@Composable
private fun rememberRailScroll(state: LazyGridState): RailScroll =
    remember(state) {
        RailScroll(
            canBack = { state.canScrollBackward },
            canForward = { state.canScrollForward },
            viewportPx = { state.layoutInfo.viewportSize.width },
            scrollBy = { delta -> state.animateScrollBy(delta) },
        )
    }

/**
 * Puts an arrow at each end of a rail that can still scroll, while a pointer is over it. A wheel scrolls the page and not the rail, and
 * a mouse cannot drag one, so on a desktop the arrows are how a rail moves; a touch screen has no pointer over anything, so it never
 * shows them.
 */
@Composable
internal fun RailArrows(
    scroll: RailScroll,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val scope = rememberCoroutineScope()
    Box(modifier.hoverable(source)) {
        content()
        if (hovered && scroll.canBack()) {
            RailArrow(
                description = stringResource(Res.string.browse_rail_back),
                backwards = true,
                onClick = { scope.launch { scroll.scrollBy(-scroll.viewportPx() * ARROW_SCROLL_FRACTION) } },
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp),
            )
        }
        if (hovered && scroll.canForward()) {
            RailArrow(
                description = stringResource(Res.string.browse_rail_forward),
                backwards = false,
                onClick = { scope.launch { scroll.scrollBy(scroll.viewportPx() * ARROW_SCROLL_FRACTION) } },
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
            )
        }
    }
}

@Composable
private fun RailArrow(
    description: String,
    backwards: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MintMarkButton(description, onClick, modifier.clip(CircleShape).background(MintColors.Page.copy(alpha = 0.86f))) {
        Arrow(MintColors.Bone, Modifier.size(18.dp).rotate(if (backwards) 180f else 0f))
    }
}

/**
 * A row of posters of any kind of title, as many as the window holds and a peek of the next, that settles on a poster after a fling.
 * [cell] draws one poster in the width it is given.
 */
@Composable
internal fun <T> PosterRow(
    items: List<T>,
    key: (T) -> Any,
    geometry: RailGeometry,
    modifier: Modifier = Modifier,
    cell: @Composable (T, Modifier) -> Unit,
) {
    val state = rememberLazyListState()
    RailArrows(rememberRailScroll(state), modifier) {
        LazyRow(
            state = state,
            flingBehavior = rememberSnapFlingBehavior(lazyListState = state),
            contentPadding = PaddingValues(horizontal = geometry.side),
            horizontalArrangement = Arrangement.spacedBy(BrowseRecipes.RAIL_GAP_DP.dp),
        ) {
            items(items, key = key, contentType = { POSTER_TYPE }) { item -> cell(item, Modifier.width(geometry.poster)) }
        }
    }
}

/** Plain posters with their words: the rail of a feed that asks for nothing more. */
@Composable
internal fun PosterRail(
    items: List<TitleCard>,
    geometry: RailGeometry,
    context: TitleCellContext,
    modifier: Modifier = Modifier,
) {
    PosterRow(items, { it.mangaId }, geometry, modifier) { card, width -> TitleCell(card, context, width) }
}

/**
 * The row after the hero: the titles that follow it, each with its place in the ranking as a large numeral behind its poster. A feed in
 * time order has no places, so its posters stand alone; a film catalog's titles come as landscape cards instead.
 */
@Composable
internal fun RankedRail(
    items: List<TitleCard>,
    ranking: Boolean,
    geometry: RailGeometry,
    context: TitleCellContext,
    modifier: Modifier = Modifier,
) {
    val landscape = remember(items) { BrowseRecipes.isLandscape(items) }
    when {
        landscape -> LandscapeRail(items, ranking, geometry, context, modifier)
        !ranking -> PosterRail(items, geometry, context, modifier)
        else -> NumeralRail(items, geometry, context, modifier)
    }
}

@Composable
private fun NumeralRail(
    items: List<TitleCard>,
    geometry: RailGeometry,
    context: TitleCellContext,
    modifier: Modifier = Modifier,
) {
    NumeralRow(items, { it.mangaId }, geometry, BrowseRecipes.FIRST_RANK, modifier) { card, width -> TitleCell(card, context, width) }
}

/**
 * A row of posters of any kind of title, each with its place standing large behind its start edge: a ranking. [firstRank] is the place
 * of the first: after a hero it carries on from the hero's last, a row of its own starts at one.
 */
@Composable
internal fun <T> NumeralRow(
    items: List<T>,
    key: (T) -> Any,
    geometry: RailGeometry,
    firstRank: Int,
    modifier: Modifier = Modifier,
    cell: @Composable (T, Modifier) -> Unit,
) {
    val state = rememberLazyListState()
    RailArrows(rememberRailScroll(state), modifier.testTag(BrowseTags.RANKED)) {
        LazyRow(
            state = state,
            flingBehavior = rememberSnapFlingBehavior(lazyListState = state),
            contentPadding = PaddingValues(horizontal = geometry.side),
            horizontalArrangement = Arrangement.spacedBy(BrowseRecipes.RAIL_GAP_DP.dp),
        ) {
            itemsIndexed(items, key = { _, item -> key(item) }, contentType = { _, _ -> POSTER_TYPE }) { index, item ->
                NumeralPoster(BrowseRecipes.rankOf(index, firstRank), geometry) { cell(item, Modifier.width(geometry.poster)) }
            }
        }
    }
}

/** A poster with its place standing large behind its start edge, its foot level with the foot of the cover. */
@Composable
private fun NumeralPoster(
    rank: Int,
    geometry: RailGeometry,
    poster: @Composable () -> Unit,
) {
    Layout(
        content = {
            MintNumeral(rank.toString(), size = BrowseRecipes.numeralSizeDp(geometry.poster.value).sp, color = MintColors.Dim)
            poster()
        },
    ) { measurables, _ ->
        val numeral = measurables[0].measure(Constraints())
        val cover = measurables[1].measure(Constraints())
        val overlap = (numeral.width * BrowseRecipes.RANK_OVERLAP_FRACTION).roundToInt()
        val coverHeight = (cover.width * BrowseRecipes.POSTER_ASPECT).roundToInt()
        layout(numeral.width - overlap + cover.width, cover.height) {
            numeral.place(0, (coverHeight - numeral.height).coerceAtLeast(0))
            cover.place(numeral.width - overlap, 0)
        }
    }
}

/**
 * A title as a film catalog draws it: its still at 16 by 9 with its own logo on the foot over the page colour, or its name when it has
 * no logo or its cover is held back. In a ranking its place stands large at the foot's end.
 */
@Composable
internal fun LandscapeCard(
    card: TitleCard,
    rank: Int?,
    context: TitleCellContext,
    modifier: Modifier = Modifier,
) {
    val cover = LocalCover.current
    val logoDraw = LocalLogo.current
    val fonts = LocalMintFonts.current
    val hidden = card.coverBlurred
    TitleTarget(card, context, modifier.width(BrowseRecipes.LANDSCAPE_DP.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f / BrowseRecipes.LANDSCAPE_TALL)
                .clip(CoverShape)
                .background(MintColors.Surface),
        ) {
            cover(card.backdrop ?: card.cover, hidden, Modifier.fillMaxSize())
            if (!hidden) {
                Box(Modifier.matchParentSize().fadeToPage(PageEdge.Bottom, reach = 0.62f, hold = 0f, strength = 0.92f))
                val logo = card.logo
                Box(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 10.dp, end = 52.dp)) {
                    if (logo != null && logoDraw != null) {
                        logoDraw(logo, Modifier.height(LANDSCAPE_LOGO_DP.dp).widthIn(max = LANDSCAPE_LOGO_WIDTH_DP.dp))
                    } else {
                        BasicText(
                            card.title,
                            style = MintType.title(fonts).copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.ExtraBold),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (rank != null && !hidden) {
                MintNumeral(
                    rank.toString(),
                    Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 6.dp),
                    size = 30.sp,
                    color = MintColors.Bone,
                )
            }
            BrowseCoverBadges(card.rating, card.status, card.chapterCount, hidden, context.isInLibrary(card), context.marks)
        }
    }
}

private const val LANDSCAPE_LOGO_DP = 34
private const val LANDSCAPE_LOGO_WIDTH_DP = 150

@Composable
internal fun LandscapeRail(
    items: List<TitleCard>,
    ranking: Boolean,
    geometry: RailGeometry,
    context: TitleCellContext,
    modifier: Modifier = Modifier,
) {
    val state = rememberLazyListState()
    RailArrows(rememberRailScroll(state), modifier) {
        LazyRow(
            state = state,
            flingBehavior = rememberSnapFlingBehavior(lazyListState = state),
            contentPadding = PaddingValues(horizontal = geometry.side),
            horizontalArrangement = Arrangement.spacedBy(BrowseRecipes.RAIL_GAP_DP.dp),
        ) {
            itemsIndexed(items, key = { _, card -> card.mangaId }, contentType = { _, _ -> LANDSCAPE_TYPE }) { index, card ->
                LandscapeCard(card, if (ranking) BrowseRecipes.rankOf(index) else null, context)
            }
        }
    }
}

/**
 * The ledger: titles as ruled rows, three to a column, each a small cover, the title on two lines and how long it runs. The rail is
 * the columns side by side and settles on one after a fling.
 */
@Composable
internal fun LedgerRail(
    items: List<TitleCard>,
    geometry: RailGeometry,
    context: TitleCellContext,
    modifier: Modifier = Modifier,
) {
    val columns = remember(items) { items.chunked(BrowseRecipes.LEDGER_ROWS) }
    val state = rememberLazyListState()
    RailArrows(rememberRailScroll(state), modifier) {
        LazyRow(
            state = state,
            flingBehavior = rememberSnapFlingBehavior(lazyListState = state),
            contentPadding = PaddingValues(horizontal = geometry.side),
            horizontalArrangement = Arrangement.spacedBy((BrowseRecipes.RAIL_GAP_DP * 2).dp),
        ) {
            items(columns, key = { column -> column.first().mangaId }, contentType = { LEDGER_TYPE }) { column ->
                Column(Modifier.width(geometry.ledgerColumn)) {
                    column.forEachIndexed { index, card ->
                        if (index > 0) Hairline()
                        LedgerRow(card, context)
                    }
                }
            }
        }
    }
}

@Composable
private fun LedgerRow(
    card: TitleCard,
    context: TitleCellContext,
) {
    val cover = LocalCover.current
    val fonts = LocalMintFonts.current
    val hidden = card.coverBlurred
    val caption = titleCaption(card)
    TitleTarget(card, context, Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .width(BrowseRecipes.LEDGER_COVER_DP.dp)
                    .aspectRatio(GridRecipes.COVER_ASPECT)
                    .clip(CoverShape)
                    .background(MintColors.Surface),
            ) {
                cover(card.cover, hidden, Modifier.fillMaxSize())
                if (hidden) HiddenCoverMark(Modifier.align(Alignment.Center))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BasicText(
                    card.title,
                    style = MintType.title(fonts).copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.ExtraBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (caption != null) CaptionMono(caption, Modifier.weight(1f, fill = false))
                    if (context.isInLibrary(card)) AccentDot()
                }
            }
        }
    }
}

/**
 * Plates: covers standing on a floor, the first one at the lead size. The floor is a band of the surface tone that runs the width of
 * the rail, with the words of each title on it.
 */
@Composable
internal fun PlatesRail(
    items: List<TitleCard>,
    geometry: RailGeometry,
    context: TitleCellContext,
    modifier: Modifier = Modifier,
) {
    val state = rememberLazyListState()
    val floor = (PLATE_CAPTION_DP + PLATE_LIP_DP).dp
    RailArrows(
        rememberRailScroll(state),
        modifier.drawBehind {
            val height = floor.toPx()
            drawRect(MintColors.Surface, Offset(0f, size.height - height), Size(size.width, height))
        },
    ) {
        LazyRow(
            state = state,
            flingBehavior = rememberSnapFlingBehavior(lazyListState = state),
            contentPadding = PaddingValues(horizontal = geometry.side),
            horizontalArrangement = Arrangement.spacedBy(BrowseRecipes.RAIL_GAP_DP.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            itemsIndexed(items, key = { _, card -> card.mangaId }, contentType = { _, _ -> PLATE_TYPE }) { index, card ->
                val width = if (index == 0) geometry.poster * BrowseRecipes.LEAD_PLATE_SCALE else geometry.poster
                Plate(card, context, Modifier.width(width))
            }
        }
    }
}

@Composable
private fun Plate(
    card: TitleCard,
    context: TitleCellContext,
    modifier: Modifier = Modifier,
) {
    val cover = LocalCover.current
    val hidden = card.coverBlurred
    val caption = titleCaption(card)
    TitleTarget(card, context, modifier) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(GridRecipes.COVER_ASPECT)
                    .clip(CoverShape)
                    .background(MintColors.Surface),
            ) {
                cover(card.cover, hidden, Modifier.fillMaxSize())
                BrowseCoverBadges(card.rating, card.status, card.chapterCount, hidden, context.isInLibrary(card), context.marks)
            }
            Box(Modifier.fillMaxWidth().height(PLATE_CAPTION_DP.dp)) { CellCaption(title = card.title, source = caption, info = null) }
        }
    }
}

/**
 * The proof sheet: two rows of covers that scroll sideways, each with its title on one line. An alphabetical catalog is cut into
 * bands, each with its letter standing tall at its start.
 */
@Composable
internal fun SheetRail(
    items: List<TitleCard>,
    letters: List<LetterGroup>?,
    geometry: RailGeometry,
    context: TitleCellContext,
    modifier: Modifier = Modifier,
) {
    val state = rememberLazyGridState()
    val gap = BrowseRecipes.RAIL_GAP_DP.dp
    val rowHeight = BrowseRecipes.SHEET_COVER_DP.dp * BrowseRecipes.POSTER_ASPECT + SHEET_CAPTION_DP.dp
    RailArrows(rememberRailScroll(state), modifier.testTag(BrowseTags.LETTER_SHEET)) {
        LazyHorizontalGrid(
            rows = GridCells.Fixed(BrowseRecipes.SHEET_ROWS),
            state = state,
            modifier = Modifier.fillMaxWidth().height(rowHeight * BrowseRecipes.SHEET_ROWS + gap * (BrowseRecipes.SHEET_ROWS - 1)),
            contentPadding = PaddingValues(horizontal = geometry.side),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            if (letters == null) {
                items(items, key = { it.mangaId }, contentType = { POSTER_TYPE }) { card -> SheetCell(card, context) }
            } else {
                for (group in letters) {
                    item(key = "spine:${group.letter}", span = { GridItemSpan(maxLineSpan) }, contentType = SPINE_TYPE) {
                        LetterSpine(group.letter)
                    }
                    items(group.indices, key = { index -> items[index].mangaId }, contentType = { POSTER_TYPE }) { index ->
                        SheetCell(items[index], context)
                    }
                }
            }
        }
    }
}

private const val SPINE_TYPE = "spine"

@Composable
private fun LetterSpine(letter: String) {
    Box(Modifier.width(SPINE_WIDTH_DP.dp).fillMaxSize(), contentAlignment = Alignment.TopStart) {
        MintNumeral(letter, size = 40.sp, color = MintColors.Dim)
    }
}

@Composable
private fun SheetCell(
    card: TitleCard,
    context: TitleCellContext,
) {
    val cover = LocalCover.current
    val fonts = LocalMintFonts.current
    val hidden = card.coverBlurred
    TitleTarget(card, context, Modifier.width(BrowseRecipes.SHEET_COVER_DP.dp)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(GridRecipes.COVER_ASPECT)
                    .clip(CoverShape)
                    .background(MintColors.Surface),
            ) {
                cover(card.cover, hidden, Modifier.fillMaxSize())
                BrowseCoverBadges(card.rating, card.status, card.chapterCount, hidden, context.isInLibrary(card), context.marks)
            }
            BasicText(
                card.title,
                style = MintType.title(fonts).copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.ExtraBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The blocks of a feed that is still on its way: posters of the surface tone, so the page holds its height. */
@Composable
internal fun SkeletonRow(
    geometry: RailGeometry,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.padding(horizontal = geometry.side),
        horizontalArrangement = Arrangement.spacedBy(BrowseRecipes.RAIL_GAP_DP.dp),
    ) {
        repeat(SKELETON_COUNT) {
            Box(
                Modifier
                    .width(geometry.poster)
                    .aspectRatio(GridRecipes.COVER_ASPECT)
                    .clip(CoverShape)
                    .background(MintColors.Surface.copy(alpha = SKELETON_ALPHA)),
            )
        }
    }
}

/**
 * One feed of the List layout: its name with See all, then its titles in the module the feed's name asks for, or the words for a feed
 * that is loading, empty or failed. A feed that fails costs only its own row.
 */
@Composable
internal fun SectionBlock(
    section: FeedSection,
    geometry: RailGeometry,
    context: TitleCellContext,
    onSeeAll: (String) -> Unit,
    onRetry: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().testTag(BrowseTags.section(section.feed.id)),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        RailHeader(section.feed.name, section.feed.id, onSeeAll, geometry)
        when (val phase = section.phase) {
            SectionPhase.Loading -> {
                SkeletonRow(geometry)
            }

            is SectionPhase.Ready -> {
                SectionRail(section.module, phase, geometry, context)
            }

            SectionPhase.Empty -> {
                SectionNote(stringResource(Res.string.browse_section_empty), geometry)
            }

            is SectionPhase.Failed -> {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = geometry.side),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionNote(stringResource(Res.string.browse_section_failed), geometry, Modifier.weight(1f), padded = false)
                    MintTextAction(
                        text = stringResource(Res.string.browse_section_retry),
                        onClick = { onRetry(section.feed.id) },
                        modifier = Modifier.testTag(BrowseTags.sectionRetry(section.feed.id)),
                        tone = MintTone.Accent,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionRail(
    module: RailModule,
    phase: SectionPhase.Ready,
    geometry: RailGeometry,
    context: TitleCellContext,
) {
    val items = phase.items
    val landscape = remember(items) { BrowseRecipes.isLandscape(items) }
    when {
        module == RailModule.Sheet && phase.letters != null -> SheetRail(items, phase.letters, geometry, context)
        landscape -> LandscapeRail(items, ranking = false, geometry, context)
        module == RailModule.Ledger -> LedgerRail(items, geometry, context)
        module == RailModule.Plates -> PlatesRail(items, geometry, context)
        module == RailModule.Sheet -> SheetRail(items, null, geometry, context)
        else -> PosterRail(items, geometry, context)
    }
}

@Composable
private fun SectionNote(
    text: String,
    geometry: RailGeometry,
    modifier: Modifier = Modifier,
    padded: Boolean = true,
) {
    val fonts = LocalMintFonts.current
    BasicText(
        text,
        modifier.then(if (padded) Modifier.padding(horizontal = geometry.side) else Modifier),
        style = MintType.body(fonts).copy(color = MintColors.Dim),
    )
}
