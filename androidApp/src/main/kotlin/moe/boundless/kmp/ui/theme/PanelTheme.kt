package moe.boundless.kmp.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import moe.boundless.core.model.design.AccentPalette
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.GlassTier
import moe.boundless.core.model.design.Metrics
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.core.model.design.TextColor

/**
 * An accent as Compose values, converted once per look change: the tint, the gradients as brushes and the small text ink. The
 * brushes run top left to bottom right across whatever they fill, as the Flutter gradients do, and their shader is built by
 * Compose per size, not per frame.
 */
@Immutable
internal class PanelAccent(
    palette: AccentPalette,
    inkColor: Color,
    onAccentColor: Color,
) {
    /** One representative color. Not legible as small text, use [ink]. */
    val tint: Color = Color(palette.tint)

    /** The 4 stops of the panel fill and the hero wordmark. The first is near black. */
    val brand: List<Color> = palette.brand.map { Color(it) }

    /** The 2 stops of buttons, pills and progress fills. */
    val stops: List<Color> = palette.accent.map { Color(it) }

    /** Text and icons drawn on [stops] and [brand] fills, in the finish of the look and at least 3 against the middle of the fill. */
    val onAccent: Color = onAccentColor

    /** The accent as small text, at least 4.5 against the page. */
    val ink: Color = inkColor

    /** The [brand] gradient. */
    val brandBrush: Brush = Brush.linearGradient(brand)

    /** The [stops] gradient. */
    val brush: Brush = Brush.linearGradient(stops)
}

/**
 * The Flutter look as Compose values, made once from a [ResolvedLook] and read through `MaterialTheme.panel`. It carries what M3
 * lacks: the hairlines, the rim, the glass tier, the accent brushes, the radii, the text roles and the metrics. Everything
 * here is final after construction, so a look change replaces the whole object and recomposes the tree once.
 */
@Immutable
internal class PanelTheme(
    /** The look this was made from, for the pure recipes of `GlassRecipe` and `AccentPalettes` that take tokens. */
    val look: ResolvedLook,
) {
    private val surface = look.surface

    /** Whether the appearance is dark. */
    val isDark: Boolean = look.dark

    /** How glass is drawn: [GlassTier.Flat] for Normal, [GlassTier.Painted] for Liquid Glass on Android. */
    val tier: GlassTier = look.tier

    /** Whether surfaces draw as glass. Selects the radii, the metrics and the type variants. */
    val isGlass: Boolean = look.isGlass

    /** Whether the painted glass backdrop of the page is drawn. */
    val ambient: Boolean = look.ambient

    /** Whether effects are held down. */
    val effectsReduced: Boolean = look.effectsReduced

    /** Whether the OS asked for more contrast. */
    val highContrast: Boolean = look.highContrast

    /** The page. */
    val background: Color = Color(surface.background)

    /** A card on the page. */
    val surfaceSolid: Color = Color(surface.surfaceSolid)

    /** Primary text. */
    val text: Color = Color(surface.text)

    /** Secondary text. */
    val textMuted: Color = Color(surface.textMuted)

    /** A hairline. Decorative, never the only cue to anything. */
    val border: Color = Color(surface.border)

    /** A stronger hairline. */
    val borderStrong: Color = Color(surface.borderStrong)

    /** The 1 line highlight inside a card's top edge. */
    val rim: Color = Color(surface.rim)

    /** The accent. */
    val accent: PanelAccent =
        PanelAccent(
            palette = look.accent,
            inkColor = Color(AccentPalettes.accentInk(look.accent.tint, surface)),
            onAccentColor =
                Color(
                    AccentPalettes.accentFillInk(
                        accent = look.accent,
                        glass = look.isGlass,
                        painted = true,
                        over = surface.background,
                        highContrast = look.highContrast,
                    ),
                ),
        )

    /** The accent as small text ink, at least 4.5 against the page. */
    val accentInk: Color get() = accent.ink

    /** The corner shapes. */
    val shapes: PanelShapes = PanelShapes(isGlass)

    /** The text roles. */
    val typography: PanelTypography = PanelTypography(PanelFonts.family(look.uiFont), isGlass, look.textScale.toFloat(), ::colorOf)

    /** The M3 color scheme the native controls read. */
    val colorScheme: ColorScheme = PanelColorScheme.of(look)

    /** The system bar spec for this surface. */
    val systemBars: SystemBarsSpec = SystemBarsSpec.of(surface)

    /** The side of a row icon mark. */
    val iconMark: Dp = Dimens.iconMark(isGlass)

    /** The corner radius of a row icon mark. */
    val iconMarkRadius: Dp = Dimens.iconMarkRadius(isGlass)

    /** The gap between a row icon mark and its label. */
    val iconLabelGap: Dp = Dimens.iconLabelGap(isGlass)

    /** The padding of a settings row. */
    val settingsRowPadding: PaddingValues = Dimens.settingsRowPadding(isGlass)

    /** The width of a divider: a 1 dp line in `border` when flat, a hairline of glass ink when glass. */
    val dividerWidth: Dp = if (isGlass) Dimens.dividerGlass else Dimens.dividerFlat

    /** The ink of a divider: [border] when flat, white or black at 10% when glass. */
    val dividerColor: Color = if (isGlass) Color(surface.glassInk(DIVIDER_GLASS_ALPHA)) else border

    /** The color a text role draws in, with [tone] for the roles that take a status color. */
    fun colorOf(
        color: TextColor,
        tone: Color = Color.Unspecified,
    ): Color =
        when (color) {
            TextColor.Text -> text
            TextColor.TextMuted -> textMuted
            TextColor.OnAccent -> accent.onAccent
            TextColor.AccentInk -> accent.ink
            TextColor.Tone -> tone
        }

    /** The Flutter look as the app starts, before the look service has resolved anything. */
    companion object {
        private const val DIVIDER_GLASS_ALPHA = Metrics.DIVIDER_GLASS_ALPHA

        /** The default look: dark, the Default accent, Normal surfaces. */
        val Default: PanelTheme by lazy { PanelTheme(ResolvedLook.Default) }
    }
}

/** The panel look in the composition. Outside [BoundlessTheme] it is the default look. */
internal val LocalPanelTheme = staticCompositionLocalOf { PanelTheme.Default }

/** The panel look next to Material's: `MaterialTheme.panel.accent`, `MaterialTheme.panel.shapes`. */
internal val MaterialTheme.panel: PanelTheme
    @Composable
    @ReadOnlyComposable
    get() = LocalPanelTheme.current
