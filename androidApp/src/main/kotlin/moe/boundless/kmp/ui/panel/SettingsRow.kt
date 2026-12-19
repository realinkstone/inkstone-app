package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.Metrics
import moe.boundless.core.model.design.StatusTones
import moe.boundless.core.model.design.SurfaceTokens
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** What a row's label is drawn in. */
internal enum class RowInk {
    /** The text ink of the surface. */
    Text,

    /** The ink on the selected row's accent fill. */
    OnAccent,

    /** The danger red of a destructive row. */
    Danger,

    /** A color the caller chose. */
    Custom,
}

/** The inks of one row: its label, its second line and its chevron. */
@Immutable
internal class RowInks(
    /** The label. */
    val label: Color,
    /** The second line. */
    val subtitle: Color,
    /** The trailing chevron. */
    val chevron: Color,
)

/** The numbers and rules of a settings row (`settings_row.dart`). Pure, so a test pins them. */
internal object SettingsRows {
    /** A row is at least this tall, so it is a full touch target. */
    const val MIN_HEIGHT_DP = 48

    /** A subtitle wraps without a limit unless a row sets one: a hint is words that must not be cut. */
    const val SUBTITLE_MAX_LINES = Int.MAX_VALUE

    /** The gap before the trailing content. */
    const val TRAILING_GAP_DP = 8

    /** The side of the trailing chevron. */
    const val CHEVRON_DP = 20

    /** The glyph in a Normal icon badge. */
    const val BADGE_GLYPH_DP = 16

    /** The gap over the second line in Normal. */
    const val SUBTITLE_TOP_FLAT_DP = 2

    /** The gap over the second line in Liquid Glass. */
    const val SUBTITLE_TOP_GLASS_DP = 3

    /** The second line on the selected fill. */
    const val SELECTED_SUBTITLE_ALPHA = 0.82f

    /** The chevron on the selected fill. */
    const val SELECTED_CHEVRON_ALPHA = 0.70f

    /** The selection inset from the row edge, across, in Liquid Glass. */
    const val SELECTION_INSET_X_DP = 6

    /** The selection inset from the row edge, down, in Liquid Glass. */
    const val SELECTION_INSET_Y_DP = 3

    /** The corner radius of the selection in Liquid Glass. */
    const val SELECTION_RADIUS_DP = 16f

    /** The gap over the second line. */
    fun subtitleTopDp(liquidGlass: Boolean): Int = if (liquidGlass) SUBTITLE_TOP_GLASS_DP else SUBTITLE_TOP_FLAT_DP

    /** What the label is drawn in: the selected fill's ink wins, then a destructive row, then the caller's color. */
    fun labelInk(
        selected: Boolean,
        destructive: Boolean,
        custom: Boolean,
    ): RowInk =
        when {
            selected -> RowInk.OnAccent
            destructive -> RowInk.Danger
            custom -> RowInk.Custom
            else -> RowInk.Text
        }

    /**
     * Whether the row draws its divider. Normal draws it under every row but the last. Liquid Glass also leaves it out under the
     * selected row, whose inset fill would meet it.
     */
    fun showsDivider(
        liquidGlass: Boolean,
        isLast: Boolean,
        selected: Boolean,
    ): Boolean = !isLast && !(liquidGlass && selected)

    /** Where the divider starts: the full width in Normal, past the icon mark (or the row padding) in Liquid Glass. */
    fun dividerInsetDp(
        liquidGlass: Boolean,
        hasIcon: Boolean,
    ): Float =
        when {
            !liquidGlass -> 0f
            hasIcon -> glassInset() + Metrics.iconMark(true).toFloat() + Metrics.iconLabelGap(true).toFloat()
            else -> glassInset()
        }

    /** The glyph ink on an icon badge: the accent's own ink when the badge is in the accent tint, else white. */
    fun badgeInk(
        badge: Int,
        accentTint: Int,
        onAccent: Int,
    ): Int = if (badge == accentTint) onAccent else Argb.WHITE

    /** The danger red as label ink on [surface]: the token itself where it reads at 4.5, else pulled toward the text ink. */
    fun dangerInk(surface: SurfaceTokens): Int {
        val onPage = Argb.liftToContrast(StatusTones.DANGER_RED, surface.text, surface.background, Argb.TEXT_CONTRAST)
        return Argb.liftToContrast(onPage, surface.text, surface.surfaceSolid, Argb.TEXT_CONTRAST)
    }

    /** The ink on the selected fill, the accent gradient: `onAccent`, or whichever of white and the near black reads with high contrast. */
    fun selectedInk(theme: PanelTheme): Int =
        AccentPalettes.accentFillInk(
            accent = theme.look.accent,
            glass = false,
            painted = true,
            over = theme.look.surface.background,
            highContrast = theme.highContrast,
        )

    /** The inks of a row in [theme]. */
    fun inks(
        theme: PanelTheme,
        selected: Boolean,
        destructive: Boolean,
        custom: Color,
    ): RowInks {
        if (selected) {
            val ink = Color(selectedInk(theme))
            return RowInks(
                label = ink,
                subtitle = ink.copy(alpha = ink.alpha * SELECTED_SUBTITLE_ALPHA),
                chevron = ink.copy(alpha = ink.alpha * SELECTED_CHEVRON_ALPHA),
            )
        }
        val label =
            when (labelInk(selected = false, destructive = destructive, custom = custom.isSpecified)) {
                RowInk.Danger -> Color(dangerInk(theme.look.surface))
                RowInk.Custom -> custom
                else -> theme.text
            }
        return RowInks(label = label, subtitle = theme.textMuted, chevron = theme.textMuted)
    }

    private fun glassInset(): Float = Metrics.settingsRowPadding(true).horizontal.toFloat()
}

/**
 * One row of a [SettingsGroup]: an optional icon, the [label] and its [subtitle], and the trailing content. The icon is the 28 dp
 * badge of Normal or the etched 30 dp mark of Liquid Glass; leave [iconColor] out for the accent tint. [trailing] keeps native
 * controls: pass a `Switch`, a `Slider` or a value with a menu. With no [trailing] a tappable row ends in a chevron. [below] puts
 * a control under the label, such as a segmented control. A [selected] row is filled with the accent, the row a split view's
 * detail pane is showing. A [destructive] row labels itself in the danger red. Set [isLast] on the last row so it draws no divider.
 * Pass the role of the control as [role]. [labelText], when given, is drawn in place of [label] (the search marks the words that hit);
 * [label] still names the row. A [subtitle] stops at [subtitleMaxLines] with [subtitleOverflow]; an address passes one line and the middle ellipsis. [leading] stands in the icon's place (a cover thumbnail). The whole row is one touch target of at least 48 dp and one node to a screen reader.
 */
@Composable
internal fun SettingsRow(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconColor: Color = Color.Unspecified,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    below: (@Composable ColumnScope.() -> Unit)? = null,
    isLast: Boolean = false,
    selected: Boolean = false,
    destructive: Boolean = false,
    labelColor: Color = Color.Unspecified,
    role: Role? = Role.Button,
    labelText: AnnotatedString? = null,
    leading: (@Composable () -> Unit)? = null,
    subtitleMaxLines: Int = SettingsRows.SUBTITLE_MAX_LINES,
    subtitleOverflow: TextOverflow = TextOverflow.Ellipsis,
    /** Actions a screen reader lists for the row, for a control the row click would otherwise hide. */
    customActions: List<CustomAccessibilityAction> = emptyList(),
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val inks = remember(theme, selected, destructive, labelColor) { SettingsRows.inks(theme, selected, destructive, labelColor) }
    val labelStyle = remember(theme, inks) { theme.typography.style(TextRole.RowLabel).copy(color = inks.label) }
    val subtitleStyle = remember(theme, inks) { theme.typography.style(TextRole.RowSubtitle).copy(color = inks.subtitle) }
    val selectionSpec =
        remember(theme, selected) {
            if (glass && selected) SurfaceRecipes.selection(SettingsRows.SELECTION_RADIUS_DP, theme.look.accent) else null
        }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(if (selected && !glass) Modifier.background(theme.accent.brush) else Modifier)
                    .then(if (onClick != null) Modifier.clickable(role = role, onClick = onClick) else Modifier)
                    .then(if (selected) Modifier.semantics { this.selected = true } else Modifier)
                    .then(if (customActions.isEmpty()) Modifier else Modifier.semantics { this.customActions = customActions }),
        ) {
            if (selectionSpec != null) {
                Spacer(
                    Modifier
                        .matchParentSize()
                        .padding(horizontal = SettingsRows.SELECTION_INSET_X_DP.dp, vertical = SettingsRows.SELECTION_INSET_Y_DP.dp)
                        .panelSurface(selectionSpec),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = SettingsRows.MIN_HEIGHT_DP.dp).padding(theme.settingsRowPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leading != null) {
                    leading()
                    Spacer(Modifier.width(theme.iconLabelGap))
                } else if (icon != null) {
                    RowIcon(icon, iconColor.takeOrElse { theme.accent.tint }, theme)
                    Spacer(Modifier.width(theme.iconLabelGap))
                }
                Column(modifier = Modifier.weight(1f)) {
                    if (labelText != null) Text(text = labelText, style = labelStyle) else Text(text = label, style = labelStyle)
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = subtitleStyle,
                            maxLines = subtitleMaxLines,
                            overflow = subtitleOverflow,
                            modifier = Modifier.padding(top = SettingsRows.subtitleTopDp(glass).dp),
                        )
                    }
                    if (below != null) below()
                }
                if (trailing != null) {
                    Spacer(Modifier.width(SettingsRows.TRAILING_GAP_DP.dp))
                    trailing()
                } else if (onClick != null) {
                    Spacer(Modifier.width(SettingsRows.TRAILING_GAP_DP.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = inks.chevron,
                        modifier = Modifier.size(SettingsRows.CHEVRON_DP.dp),
                    )
                }
            }
        }
        if (SettingsRows.showsDivider(glass, isLast, selected)) {
            Box(
                Modifier
                    .padding(start = SettingsRows.dividerInsetDp(glass, icon != null).dp)
                    .fillMaxWidth()
                    .height(theme.dividerWidth)
                    .background(theme.dividerColor),
            )
        }
    }
}

/** A row with a native switch at its end: the whole row toggles, and a screen reader hears one switch with its label. */
@Composable
internal fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconColor: Color = Color.Unspecified,
    subtitle: String? = null,
    enabled: Boolean = true,
    isLast: Boolean = false,
) {
    SettingsRow(
        label = label,
        modifier = modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        icon = icon,
        iconColor = iconColor,
        subtitle = subtitle,
        isLast = isLast,
        trailing = { Switch(checked = checked, onCheckedChange = null, enabled = enabled, colors = panelSwitchColors()) },
    )
}

@Composable
private fun RowIcon(
    icon: ImageVector,
    color: Color,
    theme: PanelTheme,
) {
    if (theme.isGlass) {
        SettingsIconMark(icon = icon, color = color, size = theme.iconMark)
        return
    }
    val ink =
        remember(color, theme) { Color(SettingsRows.badgeInk(color.toArgb(), theme.look.accent.tint, theme.accent.onAccent.toArgb())) }
    Box(
        modifier = Modifier.size(theme.iconMark).background(color, theme.shapes.button),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(SettingsRows.BADGE_GLYPH_DP.dp),
        )
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun SettingsRowPreview() =
    PreviewLooks {
        SettingsGroup(modifier = Modifier.padding(24.dp)) {
            SettingsRow(label = "Appearance", icon = Icons.Outlined.Palette, iconColor = Color(0xFF4B3AED), onClick = {})
            SettingsRow(
                label = "Library updates",
                subtitle = "Every 12 hours",
                icon = Icons.Outlined.Notifications,
                iconColor = Color(0xFFD62828),
                onClick = {},
            )
            SettingsSwitchRow(label = "Reduce visual effects", checked = true, onCheckedChange = {}, icon = Icons.Outlined.Palette)
            SettingsRow(label = "Selected row", icon = Icons.Outlined.Palette, selected = true, onClick = {})
            SettingsRow(
                label = "Clear history",
                icon = Icons.Outlined.Delete,
                iconColor =
                    Color(
                        0xFFF1595E,
                    ),
                destructive = true,
                onClick = {
                },
                isLast = true,
            )
        }
    }
