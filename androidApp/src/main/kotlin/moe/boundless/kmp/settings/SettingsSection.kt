package moe.boundless.kmp.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.panel.SectionEyebrow
import moe.boundless.kmp.ui.panel.SettingsGroup
import moe.boundless.kmp.ui.panel.SettingsRow
import moe.boundless.kmp.ui.panel.SettingsSwitchRow
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The numbers of a settings page that are not in the kit. Pure, so a test pins them. */
internal object SettingsPages {
    /** The gap over a note under a group. */
    const val NOTE_TOP_DP = 8

    /** The side inset of a note, the same as the eyebrow's. */
    const val NOTE_SIDE_DP = 4
}

/** The second line type of the look in the muted ink: a note, a value at the end of a row, text under a label set by hand. */
@Composable
internal fun settingsSubtitleStyle(): TextStyle {
    val theme = MaterialTheme.panel
    return remember(theme) { theme.typography.style(TextRole.RowSubtitle).copy(color = theme.textMuted) }
}

/**
 * One titled group of a settings page: the caps eyebrow over a [SettingsGroup] of rows, and an optional [note] under the group.
 * A null [title] draws the group alone. [info] is a longer explanation behind an (i) after the eyebrow. The page spaces its
 * sections, so the section adds no gap of its own.
 */
@Composable
internal fun SettingsSection(
    title: String?,
    modifier: Modifier = Modifier,
    info: String? = null,
    note: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (title != null) SectionEyebrow(label = title, info = info)
        SettingsGroup(content = content)
        if (note != null) SettingsNote(text = note)
    }
}

/** A short explanation under a group, in the second line type. */
@Composable
internal fun SettingsNote(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = settingsSubtitleStyle(),
        modifier =
            modifier.fillMaxWidth().padding(
                top = SettingsPages.NOTE_TOP_DP.dp,
                start = SettingsPages.NOTE_SIDE_DP.dp,
                end = SettingsPages.NOTE_SIDE_DP.dp,
            ),
    )
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun SettingsSectionPreview() =
    PreviewLooks {
        SettingsSection(
            title = "Tab bar",
            modifier = Modifier.padding(24.dp),
            note = "The bar slides away as you scroll down.",
        ) {
            SettingsSwitchRow(
                label = "Hide tab bar while scrolling",
                checked = true,
                onCheckedChange = {},
                icon = Icons.Outlined.Palette,
            )
            SettingsRow(
                label = "Restore default tabs",
                icon = Icons.Outlined.Palette,
                iconColor = Color(0xFFD62828),
                onClick = {},
                isLast = true,
            )
        }
    }
