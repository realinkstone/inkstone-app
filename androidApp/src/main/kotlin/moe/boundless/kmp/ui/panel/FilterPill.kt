package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.AccentPalette
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The numbers of the filter pill. */
internal object FilterPills {
    /** The gap between a leading mark and the label. */
    const val LEADING_GAP_DP = 6

    /** The label weight, selected or not: semibold. */
    const val LABEL_WEIGHT = 600

    /** The visual side of a round pill, drawn around its mark alone. */
    const val ROUND_DP = 40

    /** Whether a pill in a compact bar is round: every one but the one in front, which keeps its name. */
    fun isRound(
        selected: Boolean,
        compact: Boolean = true,
    ): Boolean = compact && !selected
}

/**
 * A filter or selector pill: the accent fill when [selected] (the accent gradient in Normal, accent glass in Liquid Glass) and a
 * quiet bordered fill otherwise. It has no fixed height, so a large font scale grows it and never clips the label, and its touch
 * target is at least 48 dp. [leading] is an optional mark before the [label], such as a source favicon. Put pills in a
 * [FilterPillRow] so a screen reader announces them as a group.
 */
@Composable
internal fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    accent: AccentPalette? = null,
    contentPadding: PaddingValues = Dimens.chipPadding,
    /** The label is struck through: the pill stands for something left out. */
    struck: Boolean = false,
    /** The label in its own face, such as a font picker. */
    fontFamily: FontFamily? = null,
    /** A state a screen reader adds after the name, such as locked. */
    stateText: String? = null,
) {
    val theme = MaterialTheme.panel
    val ink = remember(theme, accent, selected) { if (selected) Color(GlassFills.ink(theme.look, accent)) else theme.textMuted }
    val style =
        remember(theme, ink, struck, fontFamily) {
            theme.typography
                .style(TextRole.RowSubtitle)
                .copy(
                    color = ink,
                    fontWeight = FontWeight(FilterPills.LABEL_WEIGHT),
                    textDecoration = if (struck) TextDecoration.LineThrough else null,
                ).let { if (fontFamily != null) it.copy(fontFamily = fontFamily) else it }
        }
    Row(
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .glassFill(theme = theme, radius = PanelRadius.Pill, accent = accent, neutral = !selected)
                .clip(theme.shapes.pill)
                .selectable(selected = selected, role = Role.Button, onClick = onClick)
                .then(if (stateText != null) Modifier.semantics { stateDescription = stateText } else Modifier)
                .padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(FilterPills.LEADING_GAP_DP.dp))
        }
        Text(label, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A row of [FilterPill]s that scrolls sideways when they do not fit, one row, no fixed height. It is a selectable group, so a
 * screen reader reads the pills as one set.
 */
@Composable
internal fun FilterPillRow(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = Dimens.chipRowPadding,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()).selectableGroup().padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(Dimens.chipGap),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun FilterPillPreview() =
    PreviewLooks {
        FilterPillRow {
            FilterPill(label = "All", selected = true, onClick = {})
            FilterPill(label = "Reading", selected = false, onClick = {})
            FilterPill(label = "Completed", selected = false, onClick = {})
            FilterPill(label = "Dropped", selected = false, onClick = {})
        }
    }
