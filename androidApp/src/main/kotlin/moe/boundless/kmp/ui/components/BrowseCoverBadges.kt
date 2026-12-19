package moe.boundless.kmp.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.CoverMarks
import moe.boundless.core.model.library.PosterBadgeKind
import moe.boundless.kmp.ui.panel.CornerBadgeStack
import moe.boundless.kmp.ui.panel.toStack

/**
 * What a Browse or Search cover wears: its rating and status, each in the corner Card Badges gives it, and the In Library mark of a
 * title the reader already saved. Unlike a Library cover these have no switches: the rating and the status always show.
 */
@Composable
internal fun BoxScope.BrowseCoverBadges(
    rating: ContentRating?,
    status: MangaStatus,
    inLibrary: Boolean,
    marks: CoverMarks,
) {
    CornerBadgeStack(modifier = Modifier.matchParentSize()) {
        if (rating != null) RatingBadge(rating, Modifier.corner(marks.cornerOf(PosterBadgeKind.ContentRating).toStack()))
        StatusBadge(status, Modifier.corner(marks.cornerOf(PosterBadgeKind.ReadingStatus).toStack()))
        if (inLibrary) InLibraryChip(Modifier.corner(marks.cornerOf(PosterBadgeKind.InLibrary).toStack()))
    }
}
