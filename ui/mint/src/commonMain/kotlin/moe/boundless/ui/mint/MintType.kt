package moe.boundless.ui.mint

import androidx.compose.foundation.LocalIndication
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * The two Mint faces: [display] is Archivo (heavy and wide for headlines and buttons, normal for body), [mono] is IBM Plex Mono for
 * labels. [displayWide] and [buttonWide] carry the width axis where the font has one.
 */
@Immutable
public class MintFonts(
    public val display: FontFamily,
    public val displayWide: FontFamily,
    public val buttonWide: FontFamily,
    public val mono: FontFamily,
) {
    public companion object {
        /** The system stand ins, until the bundled fonts load. */
        public val System: MintFonts = MintFonts(FontFamily.Default, FontFamily.Default, FontFamily.Default, FontFamily.Monospace)
    }
}

public val LocalMintFonts: androidx.compose.runtime.ProvidableCompositionLocal<MintFonts> =
    staticCompositionLocalOf { MintFonts.System }

/** The text roles. Display text is set in capitals by the caller, so a screen reader still reads the words as written. */
public object MintType {
    private val tight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)

    public fun display(fonts: MintFonts): TextStyle =
        TextStyle(
            fontFamily = fonts.displayWide,
            // Inkstone sets headlines in Instrument Serif, which has one weight: a heavier one would be faked.
            fontWeight = FontWeight.Normal,
            color = MintColors.Bone,
            letterSpacing = (-0.02).em,
            lineHeight = 0.92.em,
            lineHeightStyle = tight,
        )

    public fun figure(fonts: MintFonts): TextStyle =
        TextStyle(fontFamily = fonts.buttonWide, fontWeight = FontWeight.ExtraBold, color = MintColors.Bone, fontSize = 22.sp)

    public fun button(fonts: MintFonts): TextStyle =
        TextStyle(fontFamily = fonts.buttonWide, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 0.01.em)

    public fun title(fonts: MintFonts): TextStyle =
        TextStyle(
            fontFamily = fonts.display,
            fontWeight = FontWeight.SemiBold,
            color = MintColors.Bone,
            fontSize = 16.sp,
            lineHeight = 21.sp,
        )

    public fun body(fonts: MintFonts): TextStyle =
        TextStyle(fontFamily = fonts.display, fontWeight = FontWeight.Normal, color = MintColors.Body, fontSize = 15.sp, lineHeight = 23.sp)

    public fun label(fonts: MintFonts): TextStyle =
        TextStyle(fontFamily = fonts.mono, fontWeight = FontWeight.Normal, color = MintColors.Dim, fontSize = 12.sp, lineHeight = 17.sp)
}

/**
 * Whether the page heads at the top of the tabs are drawn small: the page name stays in the bar and the giant word is left out. The
 * reader's choice in Appearance; every tab reads it, and a page below the tabs keeps its own head.
 */
public val LocalCompactTops: androidx.compose.runtime.ProvidableCompositionLocal<Boolean> =
    androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * Sets the fonts, the [shade] and the reader's accent ([MintColors.Gold] unless they picked another) for everything under it. On the
 * light page a pale accent is deepened so its marks and words stay readable on paper.
 */
@Composable
public fun MintTheme(
    accent: androidx.compose.ui.graphics.Color = MintColors.Gold,
    shade: MintShade = MintShades.current,
    fonts: MintFonts = rememberMintFonts(),
    compactTops: Boolean = LocalCompactTops.current,
    content: @Composable () -> Unit,
) {
    if (MintShades.current != shade) MintShades.current = shade
    val shown = if (shade == MintShade.Light) accentOnPaper(accent) else accent
    CompositionLocalProvider(
        LocalMintFonts provides fonts,
        LocalMintAccent provides shown,
        LocalCompactTops provides compactTops,
        LocalIndication provides MintNoIndication,
        content = content,
    )
}

/** [accent] deepened toward ink until it reads on the paper page (4.5 to 1, so small accent words pass too), unchanged when it already does. */
public fun accentOnPaper(accent: androidx.compose.ui.graphics.Color): androidx.compose.ui.graphics.Color {
    var c = accent
    var step = 0
    while (c.luminance() > 0.155f && step < 8) {
        c = lerp(c, MintPalette.Light.bone, 0.15f)
        step++
    }
    return c
}
