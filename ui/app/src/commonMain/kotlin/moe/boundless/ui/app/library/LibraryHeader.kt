package moe.boundless.ui.app.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.library.ContinueRailStyle
import moe.boundless.feature.library.ContinueCard
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.PosterGround
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.library_continue_new
import moe.boundless.ui.app.resources.library_hero_continue
import moe.boundless.ui.app.resources.library_title
import moe.boundless.ui.mint.CoverTag
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.LocalCompactTops
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.PageEdge
import moe.boundless.ui.mint.fadeToPage
import org.jetbrains.compose.resources.stringResource

/** The numbers of the Continue hero. Pure, so a test pins them. */
internal object HeroRecipes {
    /** The height of the hero on a phone and on a wide window. */
    const val HEIGHT_DP = 340
    const val WIDE_HEIGHT_DP = 340

    /** From this width on the art keeps to the end side and the words take the start side. */
    const val WIDE_DP = 720

    /** The share of the width the art takes in the wide layout, and the share the words take. */
    const val WIDE_ART_FRACTION = 0.6f
    const val WIDE_TEXT_FRACTION = 0.4f

    /** The title of the hero. */
    const val TITLE_SP = 30
    const val TITLE_LINE_SP = 32

    /** How far the foot of the words and of the button stand above the foot of the hero. */
    const val BUTTON_BOTTOM_DP = 24
    const val TEXT_BOTTOM_DP = BUTTON_BOTTOM_DP + 54 + 18

    /** The size of a pager dot. */
    const val DOT_DP = 6

    /** More cards than this are counted in words ("3 / 12") instead of dots. */
    const val MAX_DOTS = 8

    /** The title is the largest the width allows up to this size, so a wide window does not get a shout across it. */
    const val HEADLINE_LARGEST_SP = 104

    /** How far the headline scrolls before the bar says the title in its place. */
    const val HEADLINE_GONE_DP = 64
}

/** What the pager of the hero says about the place in it. Pure, so a test pins it. */
internal object HeroRules {
    /** Whether the place is told in dots (a few cards) rather than in words. */
    fun usesDots(count: Int): Boolean = count in 2..HeroRecipes.MAX_DOTS

    /** "3 / 12" for the page at [current] (counted from zero) of [count]. */
    fun place(
        count: Int,
        current: Int,
    ): String = "${current.coerceIn(0, (count - 1).coerceAtLeast(0)) + 1} / $count"
}

/** The key and content type of the item that holds the header, and of the one that holds the shelves and chips. */
internal const val HEADER_ITEM_KEY: Int = -3
internal const val HEADER_CONTENT_TYPE = "header"
internal const val SHELVES_ITEM_KEY: Int = -4
internal const val SHELVES_CONTENT_TYPE = "shelves"

/**
 * Lets an item of a padded grid run edge to edge: it is measured [horizontal] wider on each side and placed back by as much, so the
 * grid keeps its gutters for the covers and the header is not held to them.
 */
internal fun Modifier.bleed(horizontal: Dp): Modifier =
    layout { measurable, constraints ->
        val extra = horizontal.roundToPx() * 2
        val width = constraints.maxWidth
        val placeable = measurable.measure(constraints.copy(minWidth = width + extra, maxWidth = width + extra))
        layout(width, placeable.height) { placeable.place(-extra / 2, 0) }
    }

/**
 * The top of the Library: its name set across the whole width, the count under it, then the titles to continue. In the Cards style
 * those are the hero, one large cover to a page; the Covers and Compact styles keep their shelf. With no title to continue the
 * header is the name and the count alone. It is as wide as it is given and pads its words by the gutter itself.
 */
@Composable
internal fun LibraryHeader(
    header: HeaderText?,
    continueCards: List<ContinueCard>,
    style: ContinueRailStyle,
    showNew: Boolean,
    onContinue: (ContinueCard) -> Unit,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    // Compact: the name and the count are the bar's alone, so the page opens on the titles to continue.
    val compact = LocalCompactTops.current
    Column(modifier.fillMaxWidth()) {
        if (!compact) {
            FittedHeadline(
                text = stringResource(Res.string.library_title),
                modifier = Modifier.padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter, top = 4.dp),
                largest = HeroRecipes.HEADLINE_LARGEST_SP.sp,
                animate = animate,
            )
        }
        if (header != null && !compact) {
            MonoLabel(
                headerText(header),
                Modifier.padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter, top = 12.dp).testTag(LibraryTags.HEADER),
            )
        }
        when {
            continueCards.isEmpty() -> {
                Spacer(Modifier.height(8.dp))
            }

            style == ContinueRailStyle.Cards -> {
                LibraryHero(continueCards, showNew, onContinue, Modifier.padding(top = 10.dp))
            }

            else -> {
                ContinueRow(
                    cards = continueCards,
                    onTap = onContinue,
                    modifier = Modifier.padding(top = 18.dp),
                    horizontalPadding = MintMetrics.Gutter,
                    style = style,
                    showNew = showNew,
                )
            }
        }
    }
}

/** The titles to continue as a pager of large covers, each with its episode, its progress and a button that resumes it. */
@Composable
private fun LibraryHero(
    cards: List<ContinueCard>,
    showNew: Boolean,
    onTap: (ContinueCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pager = rememberPagerState(pageCount = { cards.size })
    BoxWithConstraints(modifier.fillMaxWidth().testTag(LibraryTags.CONTINUE_ROW)) {
        val wide = maxWidth >= HeroRecipes.WIDE_DP.dp
        val height = (if (wide) HeroRecipes.WIDE_HEIGHT_DP else HeroRecipes.HEIGHT_DP).dp
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxWidth().height(height),
            beyondViewportPageCount = 1,
            key = { page -> cards[page].key },
        ) { page ->
            HeroPage(card = cards[page], wide = wide, showNew = showNew, onTap = onTap, modifier = Modifier.fillMaxSize())
        }
        if (cards.size > 1) {
            HeroPlace(
                count = cards.size,
                current = pager.currentPage,
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = MintMetrics.Gutter, bottom = HeroRecipes.BUTTON_BOTTOM_DP.dp + 20.dp),
            )
        }
    }
}

@Composable
private fun HeroPage(
    card: ContinueCard,
    wide: Boolean,
    showNew: Boolean,
    onTap: (ContinueCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    val line = rememberContinueLine(card)
    val permille = ContinueLines.barPermille(card)
    val clickLabel = continueClickLabel(card)
    Box(modifier) {
        Box(
            Modifier
                .matchParentSize()
                .testTag(LibraryTags.continueCard(card.key))
                .clickable(onClickLabel = clickLabel, role = Role.Button) { onTap(card) }
                .semantics(mergeDescendants = true) {},
        ) {
            HeroArt(card = card, wide = wide)
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(if (wide) HeroRecipes.WIDE_TEXT_FRACTION else 1f)
                    .padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter, bottom = HeroRecipes.TEXT_BOTTOM_DP.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (line != null) MonoLabel(line, Modifier.weight(1f, fill = false), MintColors.Bone)
                    if (showNew && card.newChapters > 0) {
                        CoverTag(stringResource(Res.string.library_continue_new, card.newChapters), accent = true)
                    }
                }
                BasicText(
                    card.title,
                    Modifier.padding(top = 8.dp),
                    style =
                        MintType.figure(fonts).copy(
                            fontSize = HeroRecipes.TITLE_SP.sp,
                            lineHeight = HeroRecipes.TITLE_LINE_SP.sp,
                        ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (permille != null) {
                    MintProgressBar(ShelfRecipes.fraction(permille), Modifier.padding(top = 14.dp))
                }
            }
        }
        MintButton(
            text = stringResource(Res.string.library_hero_continue),
            onClick = { onTap(card) },
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = MintMetrics.Gutter, bottom = HeroRecipes.BUTTON_BOTTOM_DP.dp),
            play = true,
        )
    }
}

/** The cover of a hero page: the shared poster ground, its art kept to the end side when the words sit beside it. */
@Composable
private fun HeroArt(
    card: ContinueCard,
    wide: Boolean,
) {
    Box(Modifier.fillMaxSize()) {
        PosterGround(
            ref = card.cover,
            blurred = card.coverBlurred,
            modifier = Modifier.fillMaxSize(),
            artFraction = if (wide) HeroRecipes.WIDE_ART_FRACTION else 1f,
        )
        if (card.coverBlurred) HiddenCoverMark(Modifier.align(Alignment.Center))
    }
}

/** The place in the hero: dots for a few cards, "3 / 12" for many. The page it is at is in the accent. */
@Composable
private fun HeroPlace(
    count: Int,
    current: Int,
    modifier: Modifier = Modifier,
) {
    if (HeroRules.usesDots(count)) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            val accent = LocalMintAccent.current
            repeat(count) { index ->
                Box(
                    Modifier
                        .size(HeroRecipes.DOT_DP.dp)
                        .clip(CircleShape)
                        .background(if (index == current) accent else MintColors.Bone.copy(alpha = 0.3f)),
                )
            }
        }
    } else {
        MonoLabel(HeroRules.place(count, current), modifier, MintColors.Bone)
    }
}

/** What stands above the cards in the one scrolling page: the header and the shelves with the chips, either of which may be absent. */
@Immutable
internal class LibraryLeading(
    val header: (@Composable () -> Unit)?,
    val shelves: (@Composable () -> Unit)?,
) {
    /** How many items of the page stand above the cards. */
    val count: Int get() = (if (header != null) 1 else 0) + (if (shelves != null) 1 else 0)
}

/** Where the page is, in the numbers the lazy list reports. Pure, so a test pins it. */
internal object ScrollRules {
    /** The item a new query lands on: a page below the header goes back to the shelves, one at the top stays where it is. */
    fun landing(
        current: Int,
        settle: Int,
    ): Int = if (current > settle) settle else current

    /** The item the shelves are, which is the one a new query settles on. */
    fun settleIndex(leadingCount: Int): Int = (leadingCount - 1).coerceAtLeast(0)

    /** Whether the shelves have scrolled off the top, so a copy of them stays pinned under the bar. */
    fun pinned(
        index: Int,
        offset: Int,
        railIndex: Int,
    ): Boolean = index > railIndex || (index == railIndex && offset > 0)

    /** Whether the bar says the title: with no header to say it, or once the headline has scrolled off. */
    fun titleShown(
        headerShown: Boolean,
        index: Int,
        offset: Int,
        gonePx: Float,
    ): Boolean = !headerShown || index > 0 || offset > gonePx
}
