package moe.boundless.kmp.reader.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.design.StatusTones
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.panel.PanelColors
import moe.boundless.kmp.ui.panel.SettingsGroup
import moe.boundless.kmp.ui.panel.SettingsMenuRows
import moe.boundless.kmp.ui.panel.SettingsRow
import moe.boundless.kmp.ui.panel.SettingsSwitchRow
import moe.boundless.kmp.ui.panel.panelSliderColors
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** A row that cannot be used fades; the kit's rows carry no disabled look of their own, and its switch row fades its switch. */
private fun Modifier.fadedUnless(enabled: Boolean): Modifier = if (enabled) this else alpha(PanelColors.DISABLED_ALPHA)

/** The summary of a row as the kit's second line: none when the holder has no hint, so the row stays one line. */
private fun String.asSubtitle(): String? = ifEmpty { null }

/** A switch row: the whole row is the touch target, and the switch only shows the state. */
@Composable
internal fun ToggleSettingRow(
    title: String,
    summary: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    isLast: Boolean,
    modifier: Modifier = Modifier,
) {
    SettingsSwitchRow(
        label = title,
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        subtitle = summary.asSubtitle(),
        enabled = enabled,
        isLast = isLast,
    )
}

/**
 * A slider row: the title with its value on the right, the hint, and the native slider under them in the accent. [value] is held to
 * the range by the caller; [steps] is the Material slider's own (see `SliderRules.steps`). The value is also the slider's state
 * description, so a screen reader says "37%" and not a fraction of the track.
 */
@Composable
internal fun SliderSettingRow(
    title: String,
    summary: String,
    valueText: String,
    value: Float,
    min: Float,
    max: Float,
    steps: Int,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    isLast: Boolean,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val valueStyle = remember(theme) { theme.typography.style(TextRole.RowLabel).copy(color = theme.accentInk) }
    SettingsRow(
        label = title,
        modifier = modifier.fadedUnless(enabled),
        subtitle = summary.asSubtitle(),
        trailing = { Text(text = valueText, style = valueStyle) },
        below = {
            Slider(
                value = value,
                onValueChange = onValueChange,
                modifier =
                    Modifier.fillMaxWidth().semantics {
                        contentDescription = title
                        stateDescription = valueText
                    },
                enabled = enabled,
                valueRange = min..max,
                steps = steps,
                onValueChangeFinished = onValueChangeFinished,
                colors = panelSliderColors(),
            )
        },
        isLast = isLast,
        role = null,
    )
}

/**
 * A picker row: the title and hint, and the option in force with the kit's unfold mark on the right. [onClick] opens the options:
 * for a menu it raises a flag that the caller's [menu] reads, for a long list it asks the list to open a sheet. [menu] sits beside
 * the value so a dropdown anchors to it. It is the kit's menu row with a slot for the menu, because the options keep their tags.
 */
@Composable
internal fun ChoiceSettingRow(
    title: String,
    summary: String,
    selected: String,
    enabled: Boolean,
    onClick: () -> Unit,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    menu: @Composable () -> Unit = {},
) {
    val theme = MaterialTheme.panel
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val valueStyle =
        remember(theme) {
            val base = theme.typography.style(TextRole.Body)
            base.copy(
                color = theme.textMuted,
                fontSize = SettingsMenuRows.VALUE_SIZE_SP.sp,
                lineHeight = (SettingsMenuRows.VALUE_SIZE_SP * SettingsMenuRows.VALUE_LINE_HEIGHT).sp,
                fontWeight = if (theme.isGlass) FontWeight(SettingsMenuRows.VALUE_GLASS_WEIGHT) else base.fontWeight,
            )
        }
    SettingsRow(
        label = title,
        modifier = modifier.fadedUnless(enabled),
        subtitle = summary.asSubtitle(),
        onClick = if (enabled) onClick else null,
        trailing = {
            Box {
                Row(
                    modifier = Modifier.widthIn(max = SettingsMenuRows.valueMaxWidthDp(screenWidthDp).dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = selected,
                        style = valueStyle,
                        maxLines = SettingsMenuRows.VALUE_MAX_LINES,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(SettingsMenuRows.MARK_GAP_DP.dp))
                    Icon(
                        imageVector = Icons.Rounded.UnfoldMore,
                        contentDescription = null,
                        tint = theme.textMuted,
                        modifier = Modifier.size(SettingsMenuRows.MARK_DP.dp),
                    )
                }
                menu()
            }
        },
        isLast = isLast,
        role = Role.DropdownList,
    )
}

/** One option of a picker's dropdown: its name in the label type, and the accent check beside the one in force. */
@Composable
internal fun ChoiceMenuItem(
    text: String,
    chosen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val style: TextStyle = remember(theme) { theme.typography.style(TextRole.RowLabel).copy(color = theme.text) }
    DropdownMenuItem(
        text = { Text(text = text, style = style) },
        onClick = onClick,
        modifier = modifier.semantics { this.selected = chosen },
        trailingIcon =
            if (chosen) {
                {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = theme.accentInk,
                        modifier = Modifier.size(SettingsMenuRows.CHECK_DP.dp),
                    )
                }
            } else {
                null
            },
    )
}

/** A button row; a destructive one is drawn in the danger red and its caller asks before it runs. It acts, so it has no chevron. */
@Composable
internal fun ButtonSettingRow(
    title: String,
    summary: String,
    destructive: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    isLast: Boolean,
    modifier: Modifier = Modifier,
) {
    SettingsRow(
        label = title,
        modifier = modifier.fadedUnless(enabled),
        icon = Icons.Outlined.RestartAlt,
        iconColor = if (destructive) Color(StatusTones.DANGER_RED) else Color.Unspecified,
        subtitle = summary.asSubtitle(),
        onClick = if (enabled) onClick else null,
        trailing = {},
        isLast = isLast,
        destructive = destructive,
    )
}

/** A row that opens an editor of its own (the tap grid, the floating buttons): the title, a line of state and a chevron. */
@Composable
internal fun EditorSettingRow(
    title: String,
    summary: String,
    enabled: Boolean,
    onClick: () -> Unit,
    isLast: Boolean,
    modifier: Modifier = Modifier,
) {
    SettingsRow(
        label = title,
        modifier = modifier.fadedUnless(enabled),
        subtitle = summary.asSubtitle(),
        onClick = if (enabled) onClick else null,
        isLast = isLast,
    )
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun SettingRowsPreview() =
    PreviewLooks {
        SettingsGroup(modifier = Modifier.width(360.dp)) {
            ToggleSettingRow(
                title = "Keep the screen on",
                summary = "The screen stays awake while a chapter is open.",
                checked = true,
                enabled = true,
                onCheckedChange = {},
                isLast = false,
            )
            SliderSettingRow(
                title = "Page margin",
                summary = "",
                valueText = "12%",
                value = 12f,
                min = 0f,
                max = 40f,
                steps = 0,
                enabled = true,
                onValueChange = {},
                onValueChangeFinished = {},
                isLast = false,
            )
            ChoiceSettingRow(title = "Reading mode", summary = "", selected = "Paged", enabled = true, onClick = {}, isLast = false)
            EditorSettingRow(title = "Tap zones", summary = "Left, right and center", enabled = true, onClick = {}, isLast = false)
            ButtonSettingRow(
                title = "Clear title filters",
                summary = "3 titles have their own filter",
                destructive = true,
                enabled = true,
                onClick = {},
                isLast = true,
            )
        }
    }
