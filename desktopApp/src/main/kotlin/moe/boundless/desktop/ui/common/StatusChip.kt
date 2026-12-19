package moe.boundless.desktop.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.design.StatusTones
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.theme.panel

private const val FILL_ALPHA = 0.16f
private const val RIM_ALPHA = 0.55f
private const val COVER_DIM = 0.58f

/** The word a status chip says, or null for a title whose source did not say: a grey "Unknown" on every title is noise. */
internal fun MangaStatus.chipLabel(): String? =
    when (this) {
        MangaStatus.Ongoing -> "Ongoing"
        MangaStatus.Completed -> "Completed"
        MangaStatus.Hiatus -> "Hiatus"
        MangaStatus.Cancelled -> "Cancelled"
        MangaStatus.Unknown -> null
    }

/** The traffic light tone of a status, shared with the ratings so a signal reads the same everywhere. */
internal fun MangaStatus.tone(): Color? =
    when (this) {
        MangaStatus.Ongoing -> Color(StatusTones.SAFE_GREEN)
        MangaStatus.Completed -> Color(StatusTones.COMPLETED_BLUE)
        MangaStatus.Hiatus -> Color(StatusTones.CAUTION_ORANGE)
        MangaStatus.Cancelled -> Color(StatusTones.DANGER_RED)
        MangaStatus.Unknown -> null
    }

/** The word a rating chip says, or null for a title with no rating of its own. */
internal fun ContentRating.chipLabel(): String? =
    when (this) {
        ContentRating.Unknown -> null
        ContentRating.Mature -> "Mature"
        ContentRating.Restricted -> "Restricted"
    }

internal fun ContentRating.tone(): Color? =
    when (this) {
        ContentRating.Unknown -> null
        ContentRating.Mature -> Color(StatusTones.CAUTION_ORANGE)
        ContentRating.Restricted -> Color(StatusTones.DANGER_RED)
    }

/**
 * A publication status as a small pill: a dot in the status tone and the word. It draws nothing for an unknown status. [onCover]
 * is for a chip that sits on a picture: dark glass with white text, so it reads over any cover.
 */
@Composable
internal fun StatusChip(
    status: MangaStatus,
    modifier: Modifier = Modifier,
    onCover: Boolean = false,
) {
    val label = status.chipLabel() ?: return
    val tone = status.tone() ?: return
    ToneChip(label, tone, modifier, onCover)
}

/** A title's own maturity rating as a pill in the same family as [StatusChip]. Nothing for an unrated title. */
@Composable
internal fun RatingChip(
    rating: ContentRating,
    modifier: Modifier = Modifier,
    onCover: Boolean = false,
) {
    val label = rating.chipLabel() ?: return
    val tone = rating.tone() ?: return
    ToneChip(label, tone, modifier, onCover)
}

@Composable
private fun ToneChip(
    label: String,
    tone: Color,
    modifier: Modifier,
    onCover: Boolean,
) {
    val theme = MaterialTheme.panel
    val fill = if (onCover) Color.Black.copy(alpha = COVER_DIM) else tone.copy(alpha = FILL_ALPHA)
    val ink = if (onCover) Color.White else theme.text
    Row(
        modifier
            .background(fill, theme.shapes.pill)
            .border(1.dp, tone.copy(alpha = RIM_ALPHA), theme.shapes.pill)
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(tone, CircleShape))
        FitLabel(label, style = theme.typography.style(TextRole.Badge).copy(color = ink))
    }
}
