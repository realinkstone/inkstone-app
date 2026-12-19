package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The numbers of a menu row (`settings_menu_row.dart`). Pure, so a test pins them. */
internal object SettingsMenuRows {
    /** The value text takes at most this share of the screen width, so the label keeps its room. */
    const val VALUE_MAX_WIDTH_FRACTION = 0.48f

    /** A long value wraps to this many lines and then ends in an ellipsis. */
    const val VALUE_MAX_LINES = 2

    /** The value text size. */
    const val VALUE_SIZE_SP = 14f

    /** The value line height as a multiple of its size, the body line. */
    const val VALUE_LINE_HEIGHT = 1.5f

    /** The weight of the value in Liquid Glass; Normal keeps the body weight. */
    const val VALUE_GLASS_WEIGHT = 600

    /** The gap between the value and the unfold mark. */
    const val MARK_GAP_DP = 4

    /** The side of the unfold mark. */
    const val MARK_DP = 17

    /** The side of the check beside the chosen option. */
    const val CHECK_DP = 18

    /** The widest the value text may be on a screen [screenWidthDp] wide. */
    fun valueMaxWidthDp(screenWidthDp: Int): Float = screenWidthDp * VALUE_MAX_WIDTH_FRACTION
}

/**
 * A [SettingsRow] that picks one of [options] from a native dropdown: the chosen option's label and an unfold mark end the row, as
 * the Flutter picker row does, with the chosen option checked in the menu. A long value is capped so the label keeps its room.
 * [labelOf] names an option, for the row and for the menu. A disabled row ignores taps.
 */
@Composable
internal fun <T> SettingsMenuRow(
    label: String,
    value: T,
    options: List<T>,
    labelOf: (T) -> String,
    onChange: (T) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconColor: Color = Color.Unspecified,
    subtitle: String? = null,
    isLast: Boolean = false,
    enabled: Boolean = true,
) {
    val theme = MaterialTheme.panel
    var open by remember { mutableStateOf(false) }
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
    val optionStyle = remember(theme) { theme.typography.style(TextRole.RowLabel).copy(color = theme.text) }
    SettingsRow(
        label = label,
        modifier = modifier,
        icon = icon,
        iconColor = iconColor,
        subtitle = subtitle,
        onClick = if (enabled) ({ open = true }) else null,
        role = Role.DropdownList,
        isLast = isLast,
        trailing = {
            Box {
                Row(
                    modifier = Modifier.widthIn(max = SettingsMenuRows.valueMaxWidthDp(screenWidthDp).dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = labelOf(value),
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
                PanelDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    for (option in options) {
                        val chosen = option == value
                        DropdownMenuItem(
                            text = { Text(text = labelOf(option), style = optionStyle) },
                            onClick = {
                                open = false
                                onChange(option)
                            },
                            modifier = Modifier.semantics { selected = chosen },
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
                }
            }
        },
    )
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun SettingsMenuRowPreview() =
    PreviewLooks {
        val options = remember { listOf("Paged", "Vertical strip", "Webtoon with a very long name that wraps") }
        var value by remember { mutableStateOf(options[0]) }
        SettingsGroup(modifier = Modifier.padding(24.dp)) {
            SettingsMenuRow(
                label = "Reading mode",
                value = value,
                options = options,
                labelOf = { it },
                onChange = { value = it },
                icon = Icons.Outlined.Palette,
                isLast = true,
            )
        }
    }
