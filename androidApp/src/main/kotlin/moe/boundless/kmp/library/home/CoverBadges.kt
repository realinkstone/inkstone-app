package moe.boundless.kmp.library.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.library.CardProgressStyle
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.PosterBadgeKind
import moe.boundless.feature.library.LibraryCard
import moe.boundless.feature.library.LibraryLook
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.components.CountChip
import moe.boundless.kmp.ui.components.DownloadedChip
import moe.boundless.kmp.ui.components.PinnedChip
import moe.boundless.kmp.ui.components.RatingBadge
import moe.boundless.kmp.ui.components.ScoreChip
import moe.boundless.kmp.ui.components.SourceChip
import moe.boundless.kmp.ui.components.StatusBadge
import moe.boundless.kmp.ui.panel.CornerBadgeStack
import moe.boundless.kmp.ui.panel.CornerStacks
import moe.boundless.kmp.ui.panel.ProgressTrack
import moe.boundless.kmp.ui.panel.ProgressTracks
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.panel

private val MarkSize = 24.dp
private const val MARK_ALPHA = 0.55f

/**
 * Everything drawn over a cover, through the shared corner stack: each badge in the corner Card Badges gives it (the Flutter table
 * until the reader moves one), the check circle at the top end, the progress text at the bottom start, a thin progress bar along the
 * bottom edge, and a mark in the middle of a hidden cover. Plain fills, never glass: the chips are the dark pills of the kit, which
 * read on any cover. Glass over a scrolling grid is what ADR 0008 warns against. A compact cover lifts its bottom corners by
 * [bottomBand], the height its title takes, so no chip sits on the words.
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
    val rating = CoverBadgeRules.ratingOf(card, badges)
    val status = CoverBadgeRules.statusOf(card, badges)
    val counts = CoverBadgeRules.countBadgesOf(card, badges)
    val downloaded = CoverBadgeRules.downloadedOf(card, badges)
    val score = CoverBadgeRules.scoreOf(card, badges)
    val source = CoverBadgeRules.sourceOf(card, badges)
    val progress = if (look.progressReadout == LibraryProgressReadout.None) null else ProgressReadouts.of(card)
    val ring = progress != null && look.progressStyle == CardProgressStyle.CircularBadge
    val bar = progress != null && !ring
    val lift = CornerPlan.bottomLiftDp(bar, bottomBand.value).dp
    if (card.coverBlurred) HiddenCoverMark(Modifier.align(Alignment.Center))
    CornerBadgeStack(modifier = Modifier.matchParentSize(), lift = lift) {
        if (status != null) StatusBadge(status, Modifier.corner(CornerPlan.cornerOf(PosterBadgeKind.ReadingStatus, badges)))
        if (rating != null) RatingBadge(rating, Modifier.corner(CornerPlan.cornerOf(PosterBadgeKind.ContentRating, badges)))
        if (card.pinned) {
            PinnedChip(
                Modifier.corner(CornerPlan.cornerOf(PosterBadgeKind.Pinned, badges)),
                description = stringResource(R.string.library_pinned),
            )
        }
        if (selecting) SelectionCheck(selected, Modifier.corner(CornerPlan.selection))
        if (downloaded != null) DownloadedPill(downloaded, Modifier.corner(CornerPlan.cornerOf(PosterBadgeKind.DownloadedCount, badges)))
        for (count in counts) CountPill(count, Modifier.corner(CornerPlan.cornerOf(count.kind, badges)))
        if (score != null) ScorePill(score, Modifier.corner(CornerPlan.cornerOf(PosterBadgeKind.TrackerScore, badges)))
        if (source != null) SourceChip(source, Modifier.corner(CornerPlan.cornerOf(PosterBadgeKind.Source, badges)))
        if (bar && progress != null) {
            val label = ProgressReadouts.label(progress, look.progressReadout, short = false)
            if (label != null) ReadoutPill(label, Modifier.corner(CornerPlan.readout))
        }
    }
    if (bar && progress != null) {
        ProgressTrack(
            fraction = progress.fraction,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            height = ProgressTracks.thinHeight,
            overCover = true,
        )
    }
    if (ring && progress != null) {
        val shown =
            listOfNotNull(
                PosterBadgeKind.ReadingStatus.takeIf { status != null },
                PosterBadgeKind.ContentRating.takeIf { rating != null },
                PosterBadgeKind.Pinned.takeIf { card.pinned },
                PosterBadgeKind.DownloadedCount.takeIf { downloaded != null },
                PosterBadgeKind.TrackerScore.takeIf { score != null },
                PosterBadgeKind.Source.takeIf { source != null },
            ) + counts.map { it.kind }
        val ride = if (CornerPlan.hasBottomChips(shown, badges)) ProgressRings.RIDE_DP.dp else 0.dp
        val label = ProgressReadouts.label(progress, look.progressReadout, short = true)
        ProgressRing(
            fraction = progress.fraction,
            text = label?.let { stringResource(it.res, it.first, it.second) },
            modifier =
                Modifier.align(Alignment.BottomCenter).padding(
                    bottom =
                        CornerStacks.insetDp(MaterialTheme.panel.isGlass).dp + lift + ride,
                ),
        )
    }
}

/** The tracker score chip of a cover. It says "Score 8.5" to a screen reader, not the star. */
@Composable
internal fun ScorePill(
    score: String,
    modifier: Modifier = Modifier,
) {
    ScoreChip(label = score, modifier = modifier, description = stringResource(R.string.library_badge_score, score))
}

/** The "+3" or "12" chip of a cover or a row. It says its full meaning to a screen reader, not the capped text. */
@Composable
internal fun CountPill(
    badge: CountBadge,
    modifier: Modifier = Modifier,
) {
    val description =
        when (badge) {
            is CountBadge.New -> pluralStringResource(R.plurals.library_badge_new, badge.count, badge.count)
            is CountBadge.Unread -> pluralStringResource(R.plurals.library_badge_unread, badge.count, badge.count)
        }
    CountChip(label = CoverBadgeRules.text(badge), modifier = modifier, accent = badge is CountBadge.New, description = description)
}

/** The saved chapters chip of a cover or a row. It says its full meaning to a screen reader, not the capped text. */
@Composable
internal fun DownloadedPill(
    count: Int,
    modifier: Modifier = Modifier,
) {
    val description = pluralStringResource(R.plurals.library_badge_downloaded, count, count)
    DownloadedChip(label = CoverBadgeRules.downloadedText(count), modifier = modifier, description = description)
}

/** The progress text of a card: "42%", "12/48". A dark chip, because it sits on any cover. */
@Composable
internal fun ReadoutPill(
    label: ReadoutLabel,
    modifier: Modifier = Modifier,
) {
    CountChip(label = stringResource(label.res, label.first, label.second), modifier = modifier)
}

/** The circle that shows a title is picked, or can be. The cell says the state to a screen reader, so the icon is silent. */
@Composable
internal fun SelectionCheck(
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    if (selected) {
        Icon(
            imageVector = Icons.Outlined.Check,
            contentDescription = null,
            modifier = modifier.size(MarkSize).background(theme.accent.brush, CircleShape).padding(Dimens.spaceXs),
            tint = theme.accent.onAccent,
        )
    } else {
        Icon(
            imageVector = Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            modifier = modifier.background(Color.Black.copy(alpha = MARK_ALPHA), CircleShape).size(MarkSize),
            tint = Color.White,
        )
    }
}

/** The mark on a cover the content settings hide: the picture under it is already unreadable, this says why and how to see it. */
@Composable
internal fun HiddenCoverMark(modifier: Modifier = Modifier) {
    Box(modifier = modifier) {
        Icon(
            imageVector = Icons.Outlined.VisibilityOff,
            contentDescription = stringResource(R.string.library_cover_hidden),
            modifier = Modifier.background(Color.Black.copy(alpha = MARK_ALPHA), CircleShape).padding(Dimens.spaceS).size(MarkSize),
            tint = Color.White,
        )
    }
}
