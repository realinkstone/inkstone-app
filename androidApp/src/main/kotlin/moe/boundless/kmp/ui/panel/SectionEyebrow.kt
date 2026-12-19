package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.Metrics
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The numbers of the section eyebrow (`section_eyebrow.dart`). Pure, so a test pins them. */
internal object SectionEyebrows {
    /** The padding either side of the label. */
    const val SIDE_PADDING_DP = 4

    /** The gap between the label and the info button. */
    const val INFO_GAP_DP = 2

    /** The widest the info text grows before it wraps. */
    const val INFO_MAX_WIDTH_DP = 280

    /** The side of the info glyph. */
    const val INFO_GLYPH_DP = 18

    /** The space under the label: the eyebrow to group gap, or none when the 48 dp info button already brings its own height. */
    fun bottomPaddingDp(hasInfo: Boolean): Int = if (hasInfo) 0 else Metrics.EYEBROW_GAP.toInt()

    /** The label as drawn: upper case, as the caps role asks. */
    fun text(label: String): String = label.uppercase()
}

/**
 * The small caps label over a group of settings or a day of history: the caps role in the readable accent ink. [info] is a longer
 * explanation of the whole group behind an (i) after the label; it opens in a small menu so the label itself stays short. A screen
 * reader hears the label as written and as a heading.
 */
@Composable
internal fun SectionEyebrow(
    label: String,
    modifier: Modifier = Modifier,
    info: String? = null,
) {
    val theme = MaterialTheme.panel
    val style = remember(theme) { theme.typography.style(TextRole.Caps).copy(color = theme.accentInk) }
    val text = remember(label) { SectionEyebrows.text(label) }
    Row(
        modifier =
            modifier.padding(
                start = SectionEyebrows.SIDE_PADDING_DP.dp,
                end = SectionEyebrows.SIDE_PADDING_DP.dp,
                bottom = SectionEyebrows.bottomPaddingDp(info != null).dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = style,
            modifier =
                Modifier.weight(1f, fill = false).semantics {
                    heading()
                    contentDescription = label
                },
        )
        if (info != null) {
            Spacer(Modifier.width(SectionEyebrows.INFO_GAP_DP.dp))
            InfoButton(info)
        }
    }
}

@Composable
private fun InfoButton(message: String) {
    val theme = MaterialTheme.panel
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = stringResource(R.string.look_info_button),
                tint = theme.textMuted,
                modifier = Modifier.size(SectionEyebrows.INFO_GLYPH_DP.dp),
            )
        }
        PanelDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                text = message,
                style = theme.typography.style(TextRole.RowSubtitle),
                color = theme.text,
                modifier = Modifier.widthIn(max = SectionEyebrows.INFO_MAX_WIDTH_DP.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun SectionEyebrowPreview() =
    PreviewLooks {
        Row(Modifier.padding(24.dp)) {
            SectionEyebrow(label = "Appearance")
            Spacer(Modifier.width(24.dp))
            SectionEyebrow(label = "Display", info = "How the app looks on this device.")
        }
    }
