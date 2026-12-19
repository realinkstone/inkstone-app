package app.inkstone.ui.ink

import androidx.compose.foundation.LocalIndication
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The Inkstone palette, from inkstone.web.app: a cream paper page with sumi ink in light, the warm black of the ink stone with
 * paper coloured words in dark, and one vermilion seal for the single most important thing on a screen.
 */
@Immutable
public data class InkPalette(
    val isDark: Boolean,
    /** The page. */
    val paper: Color,
    /** Headlines and what matters. */
    val ink: Color,
    /** Body text. */
    val text: Color,
    /** Labels, hints, metadata. */
    val muted: Color,
    /** Hairlines and card edges. */
    val hairline: Color,
    /** A card or tile laid on the page. */
    val tile: Color,
    /** A tile under the finger or pointer. */
    val tileHover: Color,
    /** A wash of the seal, behind a chosen row or a glow. */
    val wash: Color,
    /** The seal: primary buttons, the current place, the one word in a headline. */
    val seal: Color,
    /** Words and marks drawn on the seal. */
    val onSeal: Color,
    /** The ink drop of the mark, paper cream in both themes. */
    val drop: Color,
    /** Dims what is behind a sheet. */
    val scrim: Color,
    val danger: Color,
) {
    public companion object {
        public val Light: InkPalette =
            InkPalette(
                isDark = false,
                paper = Color(0xFFF8F3E7),
                ink = Color(0xFF1A1712),
                text = Color(0xFF4A4338),
                muted = Color(0xFF7D7462),
                hairline = Color(0x241A1712),
                tile = Color(0xFFFFFCF4),
                tileHover = Color(0xFFF1EADA),
                wash = Color(0x1FB5342A),
                seal = Color(0xFFB5342A),
                onSeal = Color(0xFFFFF8EC),
                drop = Color(0xFFF8F3E7),
                scrim = Color(0x661A1712),
                danger = Color(0xFFA92E24),
            )

        /** Dark on a true black page, so OLED pixels switch off. */
        public val Black: InkPalette
            get() = Dark.copy(paper = Color(0xFF000000), tile = Color(0xFF0E0D0B), tileHover = Color(0xFF191712))

        public val Dark: InkPalette =
            InkPalette(
                isDark = true,
                paper = Color(0xFF100E0B),
                ink = Color(0xFFF3ECDC),
                text = Color(0xFFB3A995),
                muted = Color(0xFF7D7566),
                hairline = Color(0x29F3ECDC),
                tile = Color(0xFF18150F),
                tileHover = Color(0xFF221E17),
                wash = Color(0x29E0503F),
                seal = Color(0xFFE0503F),
                onSeal = Color(0xFF100E0B),
                drop = Color(0xFFF8F3E7),
                scrim = Color(0x99000000),
                danger = Color(0xFFEF6A58),
            )
    }
}

public val LocalInkPalette: ProvidableCompositionLocal<InkPalette> = androidx.compose.runtime.compositionLocalOf { InkPalette.Dark }
public val LocalInkFonts: ProvidableCompositionLocal<InkFonts> = staticCompositionLocalOf { InkFonts.System }

/** Shorthand for the current palette and fonts inside a composable: `Ink.colors.seal`, `Ink.fonts.serif`. */
public object Ink {
    public val colors: InkPalette
        @Composable @ReadOnlyComposable
        get() = LocalInkPalette.current

    public val fonts: InkFonts
        @Composable @ReadOnlyComposable
        get() = LocalInkFonts.current
}

/** Sets the Inkstone palette and fonts for everything under it. Presses show as a tile tint drawn by each component, no ripples. */
@Composable
public fun InkTheme(
    dark: Boolean,
    black: Boolean = false,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalInkPalette provides
            animatedPalette(
                when {
                    dark && black -> InkPalette.Black
                    dark -> InkPalette.Dark
                    else -> InkPalette.Light
                },
            ),
        LocalInkFonts provides rememberInkFonts(),
        LocalIndication provides InkNoIndication,
        content = content,
    )
}

// Every colour eases to the new theme together, so a change of theme washes over the page instead of cutting.
@Composable
private fun animatedPalette(target: InkPalette): InkPalette {
    val spec =
        androidx.compose.animation.core
            .tween<Color>(InkMotion.MEDIUM, easing = InkMotion.Standard)

    @Composable
    fun a(c: Color) =
        androidx.compose.animation
            .animateColorAsState(c, spec, label = "palette")
            .value
    return InkPalette(
        isDark = target.isDark,
        paper = a(target.paper),
        ink = a(target.ink),
        text = a(target.text),
        muted = a(target.muted),
        hairline = a(target.hairline),
        tile = a(target.tile),
        tileHover = a(target.tileHover),
        wash = a(target.wash),
        seal = a(target.seal),
        onSeal = a(target.onSeal),
        drop = a(target.drop),
        scrim = a(target.scrim),
        danger = a(target.danger),
    )
}
