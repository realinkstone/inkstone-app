package moe.boundless.ui.app.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.feature.browse.TitleCard
import moe.boundless.ui.app.LocalLogo
import moe.boundless.ui.app.PosterGround
import moe.boundless.ui.app.library.HeroRules
import moe.boundless.ui.app.library.HiddenCoverMark
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.browse_hero_open
import moe.boundless.ui.app.resources.browse_hero_play
import moe.boundless.ui.app.resources.browse_hero_play_description
import moe.boundless.ui.app.resources.browse_hero_rank
import moe.boundless.ui.app.resources.browse_open_title
import moe.boundless.ui.app.resources.browse_reveal_cover
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** How far the foot of the words and of the buttons stand above the foot of the hero. */
private const val BUTTON_BOTTOM_DP = 24
private const val TEXT_BOTTOM_DP = BUTTON_BOTTOM_DP + 54 + 16
private const val TITLE_SP = 30
private const val TITLE_LINE_SP = 32
private const val LOGO_HEIGHT_DP = 68
private const val LOGO_WIDTH_DP = 260
private const val DOT_DP = 6
private const val SYNOPSIS_LINES = 3

/**
 * The lead feed as a pager of large pictures, one title to a page: the art takes the page, the page colour washes over its foot, and on
 * it stand the title (its logo where the source gives one), the place of a ranked title above it ("#1 in Popular"), the year and the
 * first tags under it, on a wide window three lines of its synopsis, and a Play button beside Open. The tags and the synopsis come
 * from [LocalTitleFacts] once the source said them. Tapping the art opens the title; a title whose cover the content settings hide
 * shows it first.
 */
@Composable
internal fun SourceHero(
    cards: List<TitleCard>,
    feedName: String,
    ranking: Boolean,
    context: TitleCellContext,
    modifier: Modifier = Modifier,
) {
    val pager = rememberPagerState(pageCount = { cards.size })
    BoxWithConstraints(modifier.fillMaxWidth().testTag(BrowseTags.HERO)) {
        val wide = maxWidth >= BrowseRecipes.WIDE_DP.dp
        val height = (if (wide) BrowseRecipes.HERO_WIDE_HEIGHT_DP else BrowseRecipes.HERO_HEIGHT_DP).dp
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxWidth().height(height),
            beyondViewportPageCount = 1,
            key = { page -> cards[page].mangaId },
        ) { page ->
            HeroPage(
                card = cards[page],
                rank = if (ranking) page + 1 else null,
                feedName = feedName,
                wide = wide,
                context = context,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (cards.size > 1) {
            HeroDots(
                count = cards.size,
                current = pager.currentPage,
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = MintMetrics.Gutter, bottom = BUTTON_BOTTOM_DP.dp + 20.dp),
            )
        }
    }
}

@Composable
private fun HeroPage(
    card: TitleCard,
    rank: Int?,
    feedName: String,
    wide: Boolean,
    context: TitleCellContext,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    val hidden = card.coverBlurred
    // What the source says of the title beyond its card, asked once; a hidden cover shows nothing more.
    val factsSource = LocalTitleFacts.current
    LaunchedEffect(factsSource, context.sourceId, card.mangaId, hidden) {
        if (!hidden) factsSource?.request(context.sourceId, card.mangaId)
    }
    val facts = if (hidden) null else (factsSource?.phase(context.sourceId, card.mangaId) as? FactsPhase.Ready)?.facts
    val rankLine = rank?.let { stringResource(Res.string.browse_hero_rank, it, feedName) }
    val factLine = heroFacts(card, facts)
    val synopsis = facts?.synopsis?.takeIf { wide }
    val openWords = stringResource(if (hidden) Res.string.browse_reveal_cover else Res.string.browse_open_title)
    val playWords = stringResource(Res.string.browse_hero_play)
    val playDescription = stringResource(Res.string.browse_hero_play_description, card.title)
    val logoDraw = LocalLogo.current
    val logo = card.logo
    Box(modifier) {
        Box(
            Modifier
                .matchParentSize()
                .clickable(onClickLabel = openWords, role = Role.Button) { context.onTap(card) }
                .semantics(mergeDescendants = true) {},
        ) {
            HeroArt(card = card, wide = wide)
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(if (wide) BrowseRecipes.WIDE_TEXT_FRACTION else 1f)
                    .padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter, bottom = TEXT_BOTTOM_DP.dp),
            ) {
                if (rankLine != null) MonoLabel(rankLine, Modifier.padding(bottom = 10.dp), color = MintColors.Bone)
                if (logo != null && logoDraw != null && !hidden) {
                    logoDraw(logo, Modifier.height(LOGO_HEIGHT_DP.dp).widthIn(max = LOGO_WIDTH_DP.dp))
                } else {
                    BasicText(
                        card.title,
                        style = MintType.figure(fonts).copy(fontSize = TITLE_SP.sp, lineHeight = TITLE_LINE_SP.sp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (factLine.isNotEmpty()) MonoLabel(factLine, Modifier.padding(top = 12.dp), color = MintColors.Body)
                if (synopsis != null) {
                    BasicText(
                        synopsis,
                        Modifier.padding(top = 10.dp),
                        style = MintType.body(fonts),
                        maxLines = SYNOPSIS_LINES,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = MintMetrics.Gutter, bottom = BUTTON_BOTTOM_DP.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!hidden) {
                MintButton(
                    text = playWords,
                    onClick = { context.actions.onPlay(card) },
                    modifier = Modifier.testTag(BrowseTags.heroPlay(card.mangaId)).semantics { contentDescription = playDescription },
                    play = true,
                )
            }
            MintTextAction(
                text = stringResource(if (hidden) Res.string.browse_reveal_cover else Res.string.browse_hero_open),
                onClick = { context.onTap(card) },
            )
        }
    }
}

/**
 * The art of a hero page: the shared poster ground, a poster at the full width and its own proportion, and in the wide layout the art
 * keeps to the end side, a still where the source gives one, with the words beside it.
 */
@Composable
private fun HeroArt(
    card: TitleCard,
    wide: Boolean,
) {
    val still = wide && card.backdrop != null
    val art = if (still) card.backdrop else card.cover ?: card.backdrop
    Box(Modifier.fillMaxSize()) {
        PosterGround(
            ref = art,
            blurred = card.coverBlurred,
            modifier = Modifier.fillMaxSize(),
            artFraction = if (wide) BrowseRecipes.WIDE_ART_FRACTION else 1f,
            still = still,
        )
        if (card.coverBlurred) HiddenCoverMark(Modifier.align(Alignment.Center))
    }
}

/** The place in the hero: dots for a few titles, "3 / 12" for many. The page it is at is in the accent. */
@Composable
private fun HeroDots(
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
                        .size(DOT_DP.dp)
                        .clip(CircleShape)
                        .background(if (index == current) accent else MintColors.Bone.copy(alpha = 0.3f)),
                )
            }
        }
    } else {
        MonoLabel(HeroRules.place(count, current), modifier, MintColors.Bone)
    }
}

/** The room the hero holds while the lead feed is on its way, so the page does not jump when it arrives. */
@Composable
internal fun HeroPlace(modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val wide = maxWidth >= BrowseRecipes.WIDE_DP.dp
        val height = (if (wide) BrowseRecipes.HERO_WIDE_HEIGHT_DP else BrowseRecipes.HERO_HEIGHT_DP).dp
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = height)
                .height(height)
                .background(MintColors.Surface.copy(alpha = 0.5f)),
        )
    }
}
