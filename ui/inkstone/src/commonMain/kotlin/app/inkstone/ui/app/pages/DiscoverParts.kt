package app.inkstone.ui.app.pages

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.inkstone.ui.app.CoverCard
import app.inkstone.ui.app.FaceCover
import app.inkstone.ui.app.LocalInkstoneHost
import app.inkstone.ui.app.countCaption
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkIcon
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkMotion
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.inkClickable
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.browse.BrowseSourceItem
import moe.boundless.feature.browse.TitleCard

/** Width of a cover in a feed row. */
internal val RowCoverWidth: Dp = 112.dp

private val HeroHeight: Dp = 440.dp

// A hero without wide art: the cover fills the width, cropped on the faces, so the card stays short instead of pretending to be a banner.
private val CompactHeroHeight: Dp = 300.dp

// Skeletons

/** One clock for a skeleton block. Only the draw phase reads it, so nothing recomposes while it runs. */
@Composable
internal fun rememberShimmer(): State<Float> {
    val clock = rememberInfiniteTransition(label = "shimmer")
    return clock.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "shimmer")
}

/** A tile with a soft band of light sweeping across it. */
internal fun Modifier.shimmer(
    phase: State<Float>,
    base: Color,
    glint: Color,
): Modifier =
    drawBehind {
        drawRect(base)
        val w = size.width
        val x = -w + phase.value * 2f * w
        drawRect(
            Brush.linearGradient(
                listOf(Color.Transparent, glint, Color.Transparent),
                start = Offset(x, 0f),
                end = Offset(x + w * 0.7f, size.height * 0.25f),
            ),
        )
    }

@Composable
internal fun Modifier.inkShimmer(phase: State<Float>): Modifier = shimmer(phase, Ink.colors.tile, Ink.colors.tileHover)

/** A cover and a line of title, while the real one loads. */
@Composable
internal fun CoverSkeleton(
    phase: State<Float>,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(InkShapes.Cover)
                .inkShimmer(phase),
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth(0.8f)
                .height(10.dp)
                .clip(CircleShape)
                .inkShimmer(phase),
        )
    }
}

/** A list row (a small cover, a title and a line under it) while the real one loads. */
@Composable
internal fun ListRowSkeleton(phase: State<Float>) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp, 64.dp).clip(InkShapes.Tile).inkShimmer(phase))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Box(
                Modifier
                    .fillMaxWidth(0.6f)
                    .height(12.dp)
                    .clip(CircleShape)
                    .inkShimmer(phase),
            )
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth(0.4f)
                    .height(10.dp)
                    .clip(CircleShape)
                    .inkShimmer(phase),
            )
        }
    }
}

/** A row title and five covers. */
@Composable
internal fun RowSkeleton(showTitle: Boolean = true) {
    val phase = rememberShimmer()
    Column(Modifier.fillMaxWidth()) {
        if (showTitle) {
            Box(
                Modifier
                    .padding(horizontal = InkSpace.Gutter)
                    .width(140.dp)
                    .height(18.dp)
                    .clip(CircleShape)
                    .inkShimmer(phase),
            )
            Spacer(Modifier.height(14.dp))
        }
        Row(
            Modifier.padding(start = InkSpace.Gutter),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) { repeat(5) { CoverSkeleton(phase, Modifier.width(RowCoverWidth)) } }
    }
}

/** The hero's shape while the lead feed loads: as tall as the hero that replaces it, dots and all, so nothing jumps. [tall] for wide art. */
@Composable
internal fun HeroSkeleton(tall: Boolean = false) {
    val phase = rememberShimmer()
    Column(Modifier.padding(horizontal = InkSpace.Gutter)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (tall) HeroHeight else CompactHeroHeight)
                .clip(InkShapes.Card)
                .inkShimmer(phase),
        )
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .size(width = 54.dp, height = 6.dp)
                .clip(CircleShape)
                .inkShimmer(phase),
        )
        Spacer(Modifier.height(24.dp))
    }
}

// Source switcher

/** A source on the switcher: its icon and name on a pill, a seal dot when pinned. */
@Composable
internal fun SourceChip(
    source: BrowseSourceItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = Ink.colors
    Row(
        Modifier
            .inkClickable(role = Role.Tab, scale = 0.95f, onClick = onClick)
            .height(42.dp)
            .clip(InkShapes.Pill)
            .background(if (selected) c.wash else c.tile)
            .border(1.dp, if (selected) c.seal else c.hairline, InkShapes.Pill)
            .padding(start = 6.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SourceIcon(source.icon, source.name, 30)
        Spacer(Modifier.width(8.dp))
        BasicText(
            source.name,
            Modifier.widthIn(max = 150.dp),
            style = InkText.action().copy(color = if (selected) c.seal else c.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (source.pinned) {
            Spacer(Modifier.width(7.dp))
            Box(Modifier.size(6.dp).clip(CircleShape).background(c.seal))
        }
    }
}

// Hero

/**
 * The featured titles of the source's lead feed, one big card each, swiped sideways. The cover fills the card and fades into the
 * page under the words, so the title, tags, summary and the Read or Watch button sit on paper whatever the picture is.
 */
@Composable
internal fun DiscoverHero(
    cards: List<TitleCard>,
    feedName: String?,
    watch: Boolean,
    onOpen: (TitleCard) -> Unit,
) {
    val pager = rememberPagerState { cards.size }
    // The banner look only when every title has the wide art for it; one short height otherwise, so swiping does not jump.
    val banners = cards.isNotEmpty() && cards.all { it.backdrop != null }
    val height = if (banners) HeroHeight else CompactHeroHeight
    Column {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = InkSpace.Gutter),
            pageSpacing = 12.dp,
            key = { cards[it].mangaId },
        ) { page -> HeroCard(cards[page], feedName, watch, height, compact = !banners) { onOpen(cards[page]) } }
        if (cards.size > 1) {
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                repeat(cards.size) { i -> HeroDot(i == pager.currentPage) }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun HeroDot(on: Boolean) {
    val c = Ink.colors
    val w by animateDpAsState(if (on) 18.dp else 6.dp, InkMotion.standard(), label = "heroDot")
    Box(
        Modifier
            .padding(horizontal = 3.dp)
            .width(w)
            .height(6.dp)
            .clip(CircleShape)
            .background(if (on) c.seal else c.hairline),
    )
}

@Composable
private fun HeroCard(
    card: TitleCard,
    feedName: String?,
    watch: Boolean,
    height: Dp,
    compact: Boolean,
    onOpen: () -> Unit,
) {
    val c = Ink.colors
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .inkClickable(role = Role.Button, scale = 0.985f, onClick = onOpen)
            .clip(InkShapes.Card)
            .background(c.tile)
            .border(1.dp, c.hairline, InkShapes.Card),
    ) {
        val host = LocalInkstoneHost.current
        val banner = card.backdrop
        if (banner != null) {
            // A source's own wide art (a film still, a drama's banner) already fits the card, so it fills it as it is.
            host.Image(banner, false, Modifier.fillMaxSize().background(c.tileHover))
        } else {
            // The cover fills the width and the crop follows the faces, kept in the top part the words leave clear.
            host.FaceCover(
                card.cover,
                card.coverBlurred,
                Modifier.fillMaxSize().background(c.tileHover),
                clear = if (compact) 0f..0.45f else 0f..0.55f,
                showWhole = false,
            )
        }
        // The picture fades into the page, so the words below always read.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to c.paper.copy(alpha = 0f),
                    0.38f to c.paper.copy(alpha = 0.08f),
                    0.66f to c.paper.copy(alpha = 0.86f),
                    1f to c.paper,
                ),
            ),
        )
        if (banner != null) {
            // Wide art is busy where the words sit, so a shade from the start edge holds them, as on a streaming site's hero.
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        0f to c.paper.copy(alpha = 0.78f),
                        0.45f to c.paper.copy(alpha = 0.35f),
                        0.75f to c.paper.copy(alpha = 0f),
                    ),
                ),
            )
        }
        if (feedName != null) {
            InkKicker(
                feedName,
                Modifier
                    .align(Alignment.TopStart)
                    .padding(14.dp)
                    .clip(InkShapes.Pill)
                    .background(c.scrim)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                color = Color.White,
            )
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(18.dp)) {
            val facts =
                buildList {
                    card.score?.let { add("Score " + formatScore(it)) }
                    addAll(card.genres)
                }
            if (facts.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    facts.take(4).forEach { HeroTag(it) }
                }
                Spacer(Modifier.height(10.dp))
            }
            val logo = card.logo
            if (logo != null && banner != null) {
                // The title's own logo stands in for its name, as on the site.
                host.Logo(
                    logo,
                    Modifier
                        .height(88.dp)
                        .widthIn(max = 340.dp)
                        .fillMaxWidth(0.6f)
                        .semantics { contentDescription = card.title },
                )
            } else {
                BasicText(card.title, style = InkText.display(if (compact) 26 else 30), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val blurb = card.blurb
            if (!blurb.isNullOrEmpty()) {
                Spacer(Modifier.height(8.dp))
                BasicText(
                    blurb,
                    style = InkText.small().copy(color = c.text),
                    maxLines = if (compact) 2 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(14.dp))
            InkButton(
                if (watch) "Watch" else "Read",
                onOpen,
                icon = if (watch) InkIcons.Play else InkIcons.Read,
            )
        }
    }
}

@Composable
private fun HeroTag(text: String) {
    val c = Ink.colors
    BasicText(
        text,
        Modifier
            .clip(InkShapes.Pill)
            .background(c.tile)
            .border(1.dp, c.hairline, InkShapes.Pill)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        style = InkText.small().copy(color = c.text),
        maxLines = 1,
    )
}

private fun formatScore(score: Double): String {
    val tenths = kotlin.math.round(score * 10).toLong()
    return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
}

// Rows

/** A feed's name with See all at its end. */
@Composable
internal fun FeedRowHeader(
    name: String,
    onSeeAll: (() -> Unit)?,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = InkSpace.Gutter, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(name, style = InkText.heading(24), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onSeeAll != null) InkButton("See all", onSeeAll, kind = InkButtonKind.Quiet, icon = InkIcons.Forward)
    }
}

/** Covers in a sideways row. A blurred cover is shown by a tap before it opens. */
@Composable
internal fun CoverRow(
    cards: List<TitleCard>,
    video: Boolean,
    isSaved: (TitleCard) -> Boolean,
    onOpen: (TitleCard) -> Unit,
    onReveal: (TitleCard) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = InkSpace.Gutter),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(cards, key = { it.mangaId }, contentType = { "cover" }) { card ->
            TitleCover(card, video, isSaved(card), Modifier.width(RowCoverWidth)) {
                if (card.coverBlurred) onReveal(card) else onOpen(card)
            }
        }
    }
}

/** A row that has nothing to show: a short note, and a retry when it failed. */
@Composable
internal fun RowNote(
    text: String,
    action: String = "Try again",
    onRetry: (() -> Unit)? = null,
    gutter: Dp = InkSpace.Gutter,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = gutter)
            .clip(InkShapes.Card)
            .background(Ink.colors.tile)
            .border(1.dp, Ink.colors.hairline, InkShapes.Card)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InkIcon(InkIcons.Discover, tint = Ink.colors.muted, size = 20.dp)
        Spacer(Modifier.width(12.dp))
        BasicText(text, style = InkText.small(), modifier = Modifier.weight(1f))
        if (onRetry != null) InkButton(action, onRetry, kind = InkButtonKind.Ghost, icon = InkIcons.Refresh)
    }
}

/** A browse title as a cover card: its age mark, status, saved ribbon and count. */
@Composable
internal fun TitleCover(
    card: TitleCard,
    video: Boolean,
    saved: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    CoverCard(
        card.title,
        card.cover,
        onClick,
        modifier,
        blurred = card.coverBlurred,
        caption = countCaption(card.chapterCount, video),
        rating = card.rating,
        status = card.status,
        saved = saved,
        series = LocalBrowseSource.current?.let { SeriesRef(sourceId = it, mangaId = card.mangaId) },
    )
}

/** The source whose titles a browse list shows, so its covers can fly to their pages. */
internal val LocalBrowseSource = compositionLocalOf<String?> { null }
