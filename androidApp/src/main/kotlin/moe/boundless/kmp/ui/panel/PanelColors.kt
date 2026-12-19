package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemColors
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.GlassKind
import moe.boundless.core.model.design.GlassRecipe
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The colors of a native switch in one look. */
@Immutable
internal class SwitchPalette(
    /** The thumb when on. */
    val checkedThumb: Color,
    /** The track when on. */
    val checkedTrack: Color,
    /** The thumb when off. */
    val uncheckedThumb: Color,
    /** The track when off. */
    val uncheckedTrack: Color,
    /** The outline of the track when off. Clear in Normal. */
    val uncheckedBorder: Color,
)

/** The colors of a native slider in one look. */
@Immutable
internal class SliderPalette(
    /** The thumb. */
    val thumb: Color,
    /** The track up to the thumb. */
    val activeTrack: Color,
    /** The track past the thumb. */
    val inactiveTrack: Color,
)

/** The colors of a native outlined text field in one look. */
@Immutable
internal class FieldPalette(
    /** The field fill. */
    val container: Color,
    /** The typed text. */
    val text: Color,
    /** The placeholder, the label and the icons at rest. */
    val muted: Color,
    /** The cursor and the focused outline. */
    val focus: Color,
    /** The outline at rest. */
    val outline: Color,
    /** The error tone. */
    val error: Color,
)

/** The colors of a native top bar in one look. */
@Immutable
internal class BarPalette(
    /** The bar over the page. */
    val container: Color,
    /** The bar with content scrolled under it. */
    val scrolledContainer: Color,
    /** The title ink. */
    val title: Color,
    /** The navigation and action icon ink: the muted ink. */
    val icon: Color,
)

/** The colors of a native navigation bar in one look. */
@Immutable
internal class NavigationPalette(
    /** The bar. */
    val container: Color,
    /** The pill behind the selected item. */
    val indicator: Color,
    /** The selected icon and label: the accent as small ink. */
    val selected: Color,
    /** An idle icon and label. */
    val idle: Color,
)

/**
 * The colors that retheme Material's own controls in the Flutter look without replacing them (design 4.1, 5). Each takes the
 * theme and returns plain colors, so a test reads every choice; the `panel...Colors` functions below turn them into the Material
 * color objects. A disabled control shows these at [DISABLED_ALPHA].
 */
internal object PanelColors {
    /** A disabled control fades to this, as the Flutter switch does. */
    const val DISABLED_ALPHA = 0.4f

    /** The off thumb of a switch. */
    val offThumb: Color = Color(0xFFB9BDCC)

    /** The off thumb of a switch on glass. */
    val offThumbGlass: Color = Color(0xFFE9EAF0)

    /** The glass track of an off switch is this much glass ink, with a stronger outline. */
    const val GLASS_TRACK_ALPHA = 0.10

    /** The outline of that track. */
    const val GLASS_TRACK_OUTLINE_ALPHA = 0.16

    /** The track of an off switch in Normal. */
    const val FLAT_TRACK_ALPHA = 0.12

    /** The inactive slider track on glass. */
    const val GLASS_SLIDER_TRACK_ALPHA = 0.14

    /** The field fill on glass. */
    const val GLASS_FIELD_ALPHA = 0.06

    /** The field outline on glass. */
    const val GLASS_FIELD_OUTLINE_ALPHA = 0.12

    /** A top bar scrolled under content is the page at this alpha on glass, so the backdrop stays faintly visible. */
    const val GLASS_SCROLLED_BAR_ALPHA = 0.88f

    /** The switch: the accent track and its ink when on, a quiet track when off. */
    fun switchPalette(theme: PanelTheme): SwitchPalette {
        val surface = theme.look.surface
        return if (theme.isGlass) {
            SwitchPalette(
                checkedThumb = theme.accent.onAccent,
                checkedTrack = theme.accent.tint,
                uncheckedThumb = offThumbGlass,
                uncheckedTrack = Color(surface.glassInk(GLASS_TRACK_ALPHA)),
                uncheckedBorder = Color(surface.glassInk(GLASS_TRACK_OUTLINE_ALPHA)),
            )
        } else {
            SwitchPalette(
                checkedThumb = theme.accent.onAccent,
                checkedTrack = theme.accent.tint,
                uncheckedThumb = offThumb,
                uncheckedTrack = Color(surface.glassInk(FLAT_TRACK_ALPHA)),
                uncheckedBorder = Color.Transparent,
            )
        }
    }

    /** The slider: the accent track and thumb in Normal, a white thumb on a gradient-ready accent track in Liquid Glass. */
    fun sliderPalette(theme: PanelTheme): SliderPalette =
        if (theme.isGlass) {
            SliderPalette(
                thumb = Color.White,
                activeTrack = theme.accent.tint,
                inactiveTrack = Color(theme.look.surface.glassInk(GLASS_SLIDER_TRACK_ALPHA)),
            )
        } else {
            SliderPalette(thumb = theme.accent.tint, activeTrack = theme.accent.tint, inactiveTrack = theme.border)
        }

    /** The outlined text field: the card color (faint glass ink in Liquid Glass), a hairline, an accent focus ring. */
    fun fieldPalette(theme: PanelTheme): FieldPalette {
        val surface = theme.look.surface
        return FieldPalette(
            container = if (theme.isGlass) Color(surface.glassInk(GLASS_FIELD_ALPHA)) else theme.surfaceSolid,
            text = theme.text,
            muted = theme.textMuted,
            focus = theme.accentInk,
            outline = if (theme.isGlass) Color(surface.glassInk(GLASS_FIELD_OUTLINE_ALPHA)) else theme.border,
            error = theme.colorScheme.error,
        )
    }

    /** The top bar: clear over the page, the page behind scrolled content, the muted ink for icons. */
    fun barPalette(theme: PanelTheme): BarPalette =
        BarPalette(
            container = Color.Transparent,
            scrolledContainer = if (theme.isGlass) theme.background.copy(alpha = GLASS_SCROLLED_BAR_ALPHA) else theme.background,
            title = theme.text,
            icon = theme.textMuted,
        )

    /** The navigation bar: the card color (painted glass density in Liquid Glass), the accent tint indicator, accent ink selected. */
    fun navigationPalette(theme: PanelTheme): NavigationPalette {
        val container =
            if (theme.isGlass) {
                theme.surfaceSolid.copy(alpha = GlassRecipe.paintedAlpha(GlassKind.Pane.frost).toFloat())
            } else {
                theme.surfaceSolid
            }
        return NavigationPalette(
            container = container,
            indicator = theme.colorScheme.secondaryContainer,
            selected = theme.accentInk,
            idle = theme.textMuted,
        )
    }
}

/** The colors of a native `Switch` in the look in use. */
@Composable
internal fun panelSwitchColors(): SwitchColors {
    val theme = MaterialTheme.panel
    val p = remember(theme) { PanelColors.switchPalette(theme) }
    val off = PanelColors.DISABLED_ALPHA
    return SwitchDefaults.colors(
        checkedThumbColor = p.checkedThumb,
        checkedTrackColor = p.checkedTrack,
        checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = p.uncheckedThumb,
        uncheckedTrackColor = p.uncheckedTrack,
        uncheckedBorderColor = p.uncheckedBorder,
        disabledCheckedThumbColor = p.checkedThumb.copy(alpha = off),
        disabledCheckedTrackColor = p.checkedTrack.copy(alpha = off),
        disabledCheckedBorderColor = Color.Transparent,
        disabledUncheckedThumbColor = p.uncheckedThumb.copy(alpha = off),
        disabledUncheckedTrackColor = p.uncheckedTrack.copy(alpha = off),
        disabledUncheckedBorderColor = p.uncheckedBorder.copy(alpha = off),
    )
}

/** The colors of a native `Slider` in the look in use. */
@Composable
internal fun panelSliderColors(): SliderColors {
    val theme = MaterialTheme.panel
    val p = remember(theme) { PanelColors.sliderPalette(theme) }
    val off = PanelColors.DISABLED_ALPHA
    return SliderDefaults.colors(
        thumbColor = p.thumb,
        activeTrackColor = p.activeTrack,
        inactiveTrackColor = p.inactiveTrack,
        activeTickColor = theme.accent.onAccent.copy(alpha = 0.5f),
        inactiveTickColor = theme.textMuted.copy(alpha = 0.5f),
        disabledThumbColor = p.thumb.copy(alpha = off),
        disabledActiveTrackColor = p.activeTrack.copy(alpha = off),
        disabledInactiveTrackColor = p.inactiveTrack.copy(alpha = off),
    )
}

/** The colors of a native `OutlinedTextField` in the look in use. */
@Composable
internal fun panelTextFieldColors(): TextFieldColors {
    val theme = MaterialTheme.panel
    val p = remember(theme) { PanelColors.fieldPalette(theme) }
    val off = PanelColors.DISABLED_ALPHA
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = p.text,
        unfocusedTextColor = p.text,
        disabledTextColor = p.text.copy(alpha = off),
        errorTextColor = p.text,
        focusedContainerColor = p.container,
        unfocusedContainerColor = p.container,
        disabledContainerColor = p.container,
        errorContainerColor = p.container,
        cursorColor = p.focus,
        errorCursorColor = p.error,
        focusedBorderColor = p.focus,
        unfocusedBorderColor = p.outline,
        disabledBorderColor = p.outline.copy(alpha = off),
        errorBorderColor = p.error,
        focusedLeadingIconColor = p.focus,
        unfocusedLeadingIconColor = p.muted,
        focusedTrailingIconColor = p.focus,
        unfocusedTrailingIconColor = p.muted,
        focusedLabelColor = p.focus,
        unfocusedLabelColor = p.muted,
        disabledLabelColor = p.muted.copy(alpha = off),
        errorLabelColor = p.error,
        focusedPlaceholderColor = p.muted,
        unfocusedPlaceholderColor = p.muted,
        disabledPlaceholderColor = p.muted.copy(alpha = off),
        errorPlaceholderColor = p.muted,
    )
}

/** The colors of a native `TopAppBar` in the look in use: a clear bar, the title in the text ink, icons in the muted ink. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun panelTopBarColors(): TopAppBarColors {
    val theme = MaterialTheme.panel
    val p = remember(theme) { PanelColors.barPalette(theme) }
    return TopAppBarDefaults.topAppBarColors(
        containerColor = p.container,
        scrolledContainerColor = p.scrolledContainer,
        navigationIconContentColor = p.icon,
        titleContentColor = p.title,
        actionIconContentColor = p.icon,
    )
}

/** What a native `NavigationBar` and its items take in the look in use. */
@Immutable
internal class PanelNavigationBarColors(
    /** The `containerColor` of the `NavigationBar`. */
    val container: Color,
    /** The `colors` of each `NavigationBarItem`. */
    val items: NavigationBarItemColors,
)

/** The colors of a native `NavigationBar`: the indicator is the secondary container, the selected icon and label the accent ink. */
@Composable
internal fun panelNavigationBarColors(): PanelNavigationBarColors {
    val theme = MaterialTheme.panel
    val p = remember(theme) { PanelColors.navigationPalette(theme) }
    val items =
        NavigationBarItemDefaults.colors(
            selectedIconColor = p.selected,
            selectedTextColor = p.selected,
            indicatorColor = p.indicator,
            unselectedIconColor = p.idle,
            unselectedTextColor = p.idle,
            disabledIconColor = p.idle.copy(alpha = PanelColors.DISABLED_ALPHA),
            disabledTextColor = p.idle.copy(alpha = PanelColors.DISABLED_ALPHA),
        )
    return PanelNavigationBarColors(p.container, items)
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun PanelColorsPreview() =
    PreviewLooks {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(Dimens.spaceM)) {
            Switch(checked = true, onCheckedChange = {}, colors = panelSwitchColors())
            Switch(checked = false, onCheckedChange = {}, colors = panelSwitchColors())
            Slider(value = 0.4f, onValueChange = {}, colors = panelSliderColors())
            OutlinedTextField(value = "Field", onValueChange = {}, colors = panelTextFieldColors(), label = { Text("Label") })
        }
    }
