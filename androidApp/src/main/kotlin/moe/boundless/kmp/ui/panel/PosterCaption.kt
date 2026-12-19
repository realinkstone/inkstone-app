package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The numbers of a poster caption (`poster_card.dart`). Pure, so a test pins them. */
internal object PosterCaptions {
    /** The gap between the cover and the title. */
    const val TITLE_GAP_DP = 7

    /** The gap over the meta line in Normal. */
    const val META_GAP_DP = 2

    /** The gap over the meta line in Liquid Glass. */
    const val META_GAP_GLASS_DP = 3

    /** The gap over the extra info line. */
    const val EXTRA_GAP_DP = 2

    /** A title wraps to two lines and then ends in an ellipsis. */
    const val TITLE_MAX_LINES = 2

    /** The extra info line size, line height multiple and weight. */
    const val EXTRA_SIZE_SP = 10.5f
    const val EXTRA_LINE_HEIGHT = 1.4f
    const val EXTRA_WEIGHT = 600

    /** The gap over the meta line. */
    fun metaGapDp(liquidGlass: Boolean): Int = if (liquidGlass) META_GAP_GLASS_DP else META_GAP_DP
}

/**
 * The text under a cover: the title in the card title type on up to two lines, the [meta] line (a chapter count, an author) in the
 * card meta type, and an optional [extraInfo] line under it. Everything is in sp and wraps, never a fixed height, so a large font
 * grows the caption and the two line title stays two lines.
 */
@Composable
internal fun PosterCaption(
    title: String,
    modifier: Modifier = Modifier,
    meta: String? = null,
    extraInfo: String? = null,
) {
    val theme = MaterialTheme.panel
    val titleStyle = remember(theme) { theme.typography.style(TextRole.CardTitle).copy(color = theme.text) }
    val metaStyle = remember(theme) { theme.typography.style(TextRole.CardMeta).copy(color = theme.textMuted) }
    val extraStyle =
        remember(theme) {
            metaStyle.copy(
                fontSize = PosterCaptions.EXTRA_SIZE_SP.sp,
                lineHeight = (PosterCaptions.EXTRA_SIZE_SP * PosterCaptions.EXTRA_LINE_HEIGHT).sp,
                fontWeight = FontWeight(PosterCaptions.EXTRA_WEIGHT),
            )
        }
    Column(modifier = modifier.padding(top = PosterCaptions.TITLE_GAP_DP.dp)) {
        Text(text = title, style = titleStyle, maxLines = PosterCaptions.TITLE_MAX_LINES, overflow = TextOverflow.Ellipsis)
        if (meta != null) {
            Text(
                text = meta,
                style = metaStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = PosterCaptions.metaGapDp(theme.isGlass).dp),
            )
        }
        if (extraInfo != null) {
            Text(
                text = extraInfo,
                style = extraStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = PosterCaptions.EXTRA_GAP_DP.dp),
            )
        }
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun PosterCaptionPreview() =
    PreviewLooks {
        PosterCaption(
            title = "A very long series title that needs two lines on a narrow cover",
            meta = "Chapter 120",
            extraInfo = "Ongoing · 120 ch · 8.5",
            modifier = Modifier.padding(24.dp).width(112.dp),
        )
    }
