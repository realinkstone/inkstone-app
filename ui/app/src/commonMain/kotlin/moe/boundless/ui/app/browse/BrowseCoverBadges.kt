package moe.boundless.ui.app.browse

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.CoverMarks
import moe.boundless.core.model.library.PosterBadgeKind
import moe.boundless.ui.app.library.CornerItem
import moe.boundless.ui.app.library.CornerPlan
import moe.boundless.ui.app.library.CornerStacks
import moe.boundless.ui.app.library.HiddenCoverMark
import moe.boundless.ui.app.library.filterLabelRes
import moe.boundless.ui.app.library.ratingWords
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.browse_in_library
import moe.boundless.ui.mint.CoverTag
import org.jetbrains.compose.resources.stringResource

/**
 * What a Browse or Search cover wears: its rating and status, each in the corner Card Badges gives it, and the In Library mark of a
 * title the reader already saved, in the accent. Unlike a Library cover these have no switches: the rating and the status always show.
 * A [hidden] cover, one the content settings blur, says so in its middle. A page may add marks of its own as [extra].
 */
@Composable
internal fun BoxScope.BrowseCoverBadges(
    rating: ContentRating?,
    status: MangaStatus,
    episodes: Int?,
    hidden: Boolean,
    inLibrary: Boolean,
    marks: CoverMarks,
    extra: List<CornerItem> = emptyList(),
) {
    val ratingText = rating?.let { ratingWords(it) }
    val statusText = coverStatus(status, episodes).takeIf { it != MangaStatus.Unknown }?.let { stringResource(it.filterLabelRes()) }
    val savedText = stringResource(Res.string.browse_in_library)
    val badges = marks.badges
    val items = mutableListOf<CornerItem>()
    if (statusText != null) items += CornerItem(CornerPlan.cornerOf(PosterBadgeKind.ReadingStatus, badges)) { CoverTag(statusText) }
    if (ratingText != null) items += CornerItem(CornerPlan.cornerOf(PosterBadgeKind.ContentRating, badges)) { CoverTag(ratingText) }
    if (inLibrary) items += CornerItem(CornerPlan.cornerOf(PosterBadgeKind.InLibrary, badges)) { CoverTag(savedText, accent = true) }
    items += extra
    if (hidden) HiddenCoverMark(Modifier.align(Alignment.Center))
    CornerStacks(items, 0.dp, Modifier.matchParentSize())
}
