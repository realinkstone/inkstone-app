package moe.boundless.ui.app.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.library.ContinueRailStyle
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.feature.library.ContinueCard
import moe.boundless.feature.library.LibraryTab
import moe.boundless.feature.library.LibraryTabKind
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.library_cell_reveal
import moe.boundless.ui.app.resources.library_continue_new
import moe.boundless.ui.app.resources.library_continue_resume
import moe.boundless.ui.app.resources.library_continue_title
import moe.boundless.ui.app.resources.library_tab_all
import moe.boundless.ui.app.resources.library_tab_uncategorized
import moe.boundless.ui.mint.AccentDot
import moe.boundless.ui.mint.CoverTag
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintPlayMark
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.MonoTabs
import moe.boundless.ui.mint.mintCaps
import moe.boundless.ui.mint.revealInStrip
import org.jetbrains.compose.resources.stringResource

private const val CONTINUE_CARD_CONTENT_TYPE = "continue_card"
private val CardShape = RoundedCornerShape(4.dp)

/** The shelves: All, Uncategorized when some title is on no shelf, then the shelves the reader shows, each with its title count. */
@Composable
internal fun LibraryRail(
    tabs: List<LibraryTab>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tabs.isEmpty()) return
    val lit = if (tabs.any { it.id == selectedId }) selectedId else tabs.first().id
    val all = stringResource(Res.string.library_tab_all)
    val uncategorized = stringResource(Res.string.library_tab_uncategorized)
    val words =
        tabs.associate { tab ->
            val name =
                when (tab.kind) {
                    LibraryTabKind.All -> all
                    LibraryTabKind.Uncategorized -> uncategorized
                    LibraryTabKind.Shelf -> tab.name.orEmpty()
                }
            tab.id to "$name ${tab.titleCount}"
        }
    MonoTabs(
        options = tabs.map { it.id },
        selected = lit,
        label = { id -> words.getValue(id) },
        onSelect = onSelect,
        modifier = modifier.padding(horizontal = MintMetrics.Gutter).testTag(LibraryTags.RAIL),
        scrollable = true,
        tabModifier = { id -> Modifier.testTag(LibraryTags.tab(id)) },
    )
}

/** The progress filters: All, Unwatched, Started, Completed, Downloaded and Tracked. The one in force has the accent dot after it. */
@Composable
internal fun LibraryChips(
    selected: LibraryProgressFilter,
    onSelect: (LibraryProgressFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strip = rememberScrollState()
    var viewport by remember { mutableIntStateOf(0) }
    Row(
        modifier
            .fillMaxWidth()
            .onSizeChanged { viewport = it.width }
            .testTag(LibraryTags.CHIPS)
            .horizontalScroll(strip)
            .padding(horizontal = MintMetrics.Gutter),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        for (filter in LibraryProgressFilter.entries) {
            key(filter) {
                val chosen = filter == selected
                Row(
                    Modifier
                        .revealInStrip(strip, viewport, chosen)
                        .testTag(LibraryTags.chip(filter))
                        .heightIn(min = 40.dp)
                        .semantics { this.selected = chosen }
                        .clickable(role = Role.Tab) { onSelect(filter) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    MonoLabel(stringResource(filter.labelRes()), color = if (chosen) MintColors.Bone else MintColors.Dim)
                    Box(Modifier.size(6.dp)) { if (chosen) AccentDot() }
                }
            }
        }
    }
}

/** The line under a Continue card's title: none, so the card keeps its percent; the "+N New" tag says what is new. */
@Suppress("UNUSED_PARAMETER")
internal fun rememberContinueLine(card: ContinueCard): String? = null

/**
 * The Continue Watching shelf: the titles the reader left unfinished, the most recent first. A tap resumes at the episode to
 * continue at, or shows a hidden cover first ([TapRules.tapContinue]). [horizontalPadding] aligns it with the list it sits in.
 */
@Composable
internal fun ContinueRow(
    cards: List<ContinueCard>,
    onTap: (ContinueCard) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 0.dp,
    style: ContinueRailStyle = ContinueRailStyle.Cards,
    showNew: Boolean = true,
) {
    BoxWithConstraints(modifier.fillMaxWidth().testTag(LibraryTags.CONTINUE_ROW)) {
        val windowDp = maxWidth.value.toDouble() + 2 * horizontalPadding.value
        val metrics = ShelfRecipes.railMetrics(style, windowDp)
        val cardWidth = ShelfRecipes.cardWidthDp(windowDp).dp
        Column(verticalArrangement = Arrangement.spacedBy(ShelfRecipes.HEADER_GAP_DP.dp)) {
            MonoLabel(
                stringResource(Res.string.library_continue_title),
                Modifier.padding(horizontal = horizontalPadding).semantics { heading() },
            )
            LazyRow(
                contentPadding = PaddingValues(start = horizontalPadding, end = horizontalPadding, bottom = ShelfRecipes.HEADER_GAP_DP.dp),
                horizontalArrangement = Arrangement.spacedBy(metrics.gapDp.dp),
            ) {
                items(cards, key = { it.key }, contentType = { "${CONTINUE_CARD_CONTENT_TYPE}_${style.name}" }) { card ->
                    when (style) {
                        ContinueRailStyle.Cards -> ContinueCardItem(card, cardWidth, onTap)
                        ContinueRailStyle.Covers -> CoverTile(card, metrics, showNew, onTap)
                        ContinueRailStyle.Compact -> CompactTile(card, metrics, showNew, onTap)
                    }
                }
            }
        }
    }
}

@Composable
internal fun continueClickLabel(card: ContinueCard): String =
    stringResource(if (card.coverBlurred) Res.string.library_cell_reveal else Res.string.library_continue_resume)

/** One shelf card: a hairline frame around the cover, the title and its line, the progress bar with its percent and the play mark. */
@Composable
private fun ContinueCardItem(
    card: ContinueCard,
    width: Dp,
    onTap: (ContinueCard) -> Unit,
) {
    val fonts = LocalMintFonts.current
    val cover = LocalCover.current
    val line = rememberContinueLine(card)
    val clickLabel = continueClickLabel(card)
    val permille = ContinueLines.barPermille(card)
    Row(
        Modifier
            .width(width)
            .clip(CardShape)
            .border(MintMetrics.Hairline, MintColors.Line, CardShape)
            .testTag(LibraryTags.continueCard(card.key))
            .clickable(onClickLabel = clickLabel, role = Role.Button) { onTap(card) }
            .semantics(mergeDescendants = true) {}
            .padding(ShelfRecipes.PADDING_DP.dp),
        horizontalArrangement = Arrangement.spacedBy(ShelfRecipes.COVER_GAP_DP.dp),
    ) {
        Box(
            Modifier
                .size(ShelfRecipes.COVER_WIDTH_DP.dp, ShelfRecipes.COVER_HEIGHT_DP.dp)
                .clip(CoverShape)
                .background(MintColors.Surface),
        ) {
            cover(card.cover, card.coverBlurred, Modifier.fillMaxSize())
            if (card.coverBlurred) HiddenCoverMark(Modifier.align(Alignment.Center))
        }
        Column(Modifier.weight(1f).heightIn(min = ShelfRecipes.COVER_HEIGHT_DP.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                BasicText(
                    card.title,
                    style =
                        MintType.title(fonts).copy(
                            fontSize = ShelfRecipes.TITLE_SP.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = (ShelfRecipes.TITLE_SP * ShelfRecipes.TITLE_LINE_HEIGHT).sp,
                        ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (line != null) CaptionMono(line)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (permille != null) {
                    MintProgressBar(ShelfRecipes.fraction(permille), Modifier.weight(1f))
                    Spacer(Modifier.width(ShelfRecipes.PERCENT_GAP_DP.dp))
                    // An episode says its time left under the title; a title says its percent here.
                    if (line == null) MonoLabel("${ShelfRecipes.percent(permille)}%", color = MintColors.Body)
                    Spacer(Modifier.width(ShelfRecipes.RESUME_GAP_DP.dp))
                } else {
                    Spacer(Modifier.weight(1f))
                }
                MintPlayMark(size = ShelfRecipes.RESUME_DP.dp)
            }
        }
    }
}

/** A line of mono words in the dim tone that gives way with an ellipsis, since a title's own words must not be cut mid letter. */
@Composable
internal fun CaptionMono(
    text: String,
    modifier: Modifier = Modifier,
    color: androidx.compose.ui.graphics.Color = MintColors.Dim,
) {
    BasicText(
        text.mintCaps(),
        modifier,
        style = MintType.label(LocalMintFonts.current).copy(color = color, fontSize = 11.sp, lineHeight = 15.sp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The Covers style: a large cover with the bar along its foot, the new episode count in a corner and a two line caption. */
@Composable
private fun CoverTile(
    card: ContinueCard,
    metrics: ShelfRecipes.RailMetrics,
    showNew: Boolean,
    onTap: (ContinueCard) -> Unit,
) {
    val fonts = LocalMintFonts.current
    val cover = LocalCover.current
    val line = rememberContinueLine(card)
    val clickLabel = continueClickLabel(card)
    val permille = ContinueLines.barPermille(card)
    Column(
        Modifier
            .width(metrics.coverWidthDp.dp)
            .testTag(LibraryTags.continueCard(card.key))
            .clickable(onClickLabel = clickLabel, role = Role.Button) { onTap(card) }
            .semantics(mergeDescendants = true) {},
    ) {
        Box(Modifier.size(metrics.coverWidthDp.dp, metrics.coverHeightDp.dp).clip(CoverShape).background(MintColors.Surface)) {
            cover(card.cover, card.coverBlurred, Modifier.fillMaxSize())
            if (card.coverBlurred) HiddenCoverMark(Modifier.align(Alignment.Center))
            if (permille != null) {
                MintProgressBar(ShelfRecipes.fraction(permille), Modifier.align(Alignment.BottomCenter), height = 3.dp, overCover = true)
            }
            if (showNew && card.newChapters > 0) {
                CoverTag(
                    stringResource(Res.string.library_continue_new, card.newChapters),
                    Modifier.align(Alignment.TopEnd).padding(COVERS_NEW_INSET_DP.dp),
                    accent = true,
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = COVERS_TEXT_GAP_DP.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(
                card.title,
                style = MintType.title(fonts).copy(fontSize = COVERS_TITLE_SP.sp, lineHeight = (COVERS_TITLE_SP * TILE_LINE_HEIGHT).sp),
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val caption = line ?: card.progressPermille?.let { "${ShelfRecipes.percent(it)}%" }
            if (caption != null) CaptionMono(caption)
        }
    }
}

/** The Compact style: a small cover with a thin bar on it and two lines of title. */
@Composable
private fun CompactTile(
    card: ContinueCard,
    metrics: ShelfRecipes.RailMetrics,
    showNew: Boolean,
    onTap: (ContinueCard) -> Unit,
) {
    val fonts = LocalMintFonts.current
    val cover = LocalCover.current
    val clickLabel = continueClickLabel(card)
    val permille = ContinueLines.barPermille(card)
    Column(
        Modifier
            .width(metrics.coverWidthDp.dp)
            .testTag(LibraryTags.continueCard(card.key))
            .clickable(onClickLabel = clickLabel, role = Role.Button) { onTap(card) }
            .semantics(mergeDescendants = true) {},
    ) {
        Box(Modifier.size(metrics.coverWidthDp.dp, metrics.coverHeightDp.dp).clip(CoverShape).background(MintColors.Surface)) {
            cover(card.cover, card.coverBlurred, Modifier.fillMaxSize())
            if (card.coverBlurred) HiddenCoverMark(Modifier.align(Alignment.Center))
            if (showNew && card.newChapters > 0) {
                CoverTag(
                    stringResource(Res.string.library_continue_new, card.newChapters),
                    Modifier.align(Alignment.TopEnd).padding(COMPACT_NEW_INSET_DP.dp),
                )
            }
            if (permille != null) {
                MintProgressBar(
                    ShelfRecipes.fraction(permille),
                    Modifier.align(Alignment.BottomCenter),
                    height = COMPACT_BAR_DP.dp,
                    overCover = true,
                )
            }
        }
        BasicText(
            card.title,
            Modifier.fillMaxWidth().padding(top = COMPACT_TEXT_GAP_DP.dp),
            style = MintType.title(fonts).copy(fontSize = COMPACT_TITLE_SP.sp, lineHeight = (COMPACT_TITLE_SP * TILE_LINE_HEIGHT).sp),
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val COVERS_TITLE_SP = 13f
private const val TILE_LINE_HEIGHT = 1.3f
private const val COVERS_NEW_INSET_DP = 6
private const val COVERS_TEXT_GAP_DP = 8
private const val COMPACT_TITLE_SP = 11.5f
private const val COMPACT_BAR_DP = 3
private const val COMPACT_NEW_INSET_DP = 4
private const val COMPACT_TEXT_GAP_DP = 5
