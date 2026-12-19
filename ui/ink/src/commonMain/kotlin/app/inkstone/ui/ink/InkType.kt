package app.inkstone.ui.ink

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.inkstone.ui.ink.resources.Res
import app.inkstone.ui.ink.resources.instrument_serif
import app.inkstone.ui.ink.resources.inter_medium
import app.inkstone.ui.ink.resources.inter_regular
import app.inkstone.ui.ink.resources.inter_semibold
import app.inkstone.ui.ink.resources.plex_mono_medium
import app.inkstone.ui.ink.resources.plex_mono_regular
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.Font

/** The three Inkstone faces: [serif] for headlines (Instrument Serif), [sans] for everything read (Inter), [mono] for labels. */
@Immutable
public class InkFonts(
    public val serif: FontFamily,
    public val sans: FontFamily,
    public val mono: FontFamily,
) {
    public companion object {
        public val System: InkFonts = InkFonts(FontFamily.Serif, FontFamily.Default, FontFamily.Monospace)
    }
}

/** The bundled faces, all under the SIL Open Font License (ui/ink/licenses). Instrument Serif has one weight; italics are drawn by the system. */
@Composable
public fun rememberInkFonts(): InkFonts =
    InkFonts(
        serif = FontFamily(Font(Res.font.instrument_serif, FontWeight.Normal)),
        sans =
            FontFamily(
                Font(Res.font.inter_regular, FontWeight.Normal),
                Font(Res.font.inter_medium, FontWeight.Medium),
                Font(Res.font.inter_semibold, FontWeight.SemiBold),
                Font(Res.font.inter_semibold, FontWeight.Bold),
            ),
        mono = FontFamily(Font(Res.font.plex_mono_regular, FontWeight.Normal), Font(Res.font.plex_mono_medium, FontWeight.Medium)),
    )

/** The type scale. Sizes are for phones; the desktop shell scales the display roles up. */
public object InkText {
    /** The page headline: serif, tight. Pair a word in [italicSeal] for the website's "All your sources, *one link.*". */
    @Composable
    public fun display(size: Int = 44): TextStyle =
        TextStyle(
            fontFamily = Ink.fonts.serif,
            fontSize = size.sp,
            lineHeight = (size * 1.02f).sp,
            letterSpacing = (-0.02).em,
            color = Ink.colors.ink,
        )

    /** A section head in serif. */
    @Composable
    public fun heading(size: Int = 26): TextStyle =
        TextStyle(
            fontFamily = Ink.fonts.serif,
            fontSize = size.sp,
            lineHeight = (size * 1.1f).sp,
            letterSpacing = (-0.01).em,
            color = Ink.colors.ink,
        )

    @Composable
    public fun title(): TextStyle =
        TextStyle(
            fontFamily = Ink.fonts.sans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            color = Ink.colors.ink,
        )

    @Composable
    public fun body(): TextStyle = TextStyle(fontFamily = Ink.fonts.sans, fontSize = 15.sp, lineHeight = 23.sp, color = Ink.colors.text)

    @Composable
    public fun small(): TextStyle = TextStyle(fontFamily = Ink.fonts.sans, fontSize = 13.sp, lineHeight = 18.sp, color = Ink.colors.muted)

    /** Buttons and pills. */
    @Composable
    public fun action(): TextStyle =
        TextStyle(fontFamily = Ink.fonts.sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp)

    /** The small capitals label above a headline or a group ("EXTENSIONS", "ADD TO"). Callers pass the words as written. */
    @Composable
    public fun kicker(): TextStyle =
        TextStyle(
            fontFamily = Ink.fonts.mono,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            letterSpacing = 0.12.em,
            color = Ink.colors.muted,
        )

    /** A figure in a stat strip. */
    @Composable
    public fun figure(size: Int = 40): TextStyle =
        TextStyle(
            fontFamily = Ink.fonts.serif,
            fontSize = size.sp,
            lineHeight = size.sp,
            letterSpacing = (-0.03).em,
            color = Ink.colors.ink,
        )

    /** The seal word of a headline: serif italic in the seal colour. */
    @Composable
    public fun italicSeal(): androidx.compose.ui.text.SpanStyle =
        androidx.compose.ui.text
            .SpanStyle(fontStyle = FontStyle.Italic, color = Ink.colors.seal)
}

/**
 * A press washes what is pressed with the ink: it rises in quickly and fades out slowly, so a tap reads as a touch on paper and
 * not a flicker. Components that draw their own press state opt out with `indication = null`.
 */
public object InkNoIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressTintNode(interactionSource)

    override fun equals(other: Any?): Boolean = other === this

    override fun hashCode(): Int = 1
}

private class PressTintNode(
    private val source: InteractionSource,
) : Modifier.Node(),
    DrawModifierNode,
    androidx.compose.ui.node.CompositionLocalConsumerModifierNode {
    private val level =
        androidx.compose.animation.core
            .Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { interaction ->
                val down = interaction is PressInteraction.Press
                coroutineScope.launch {
                    level.animateTo(
                        if (down) 1f else 0f,
                        androidx.compose.animation.core
                            .tween(if (down) 90 else 320, easing = InkMotion.Standard),
                    )
                }
            }
        }
        coroutineScope.launch {
            androidx.compose.runtime
                .snapshotFlow { level.value }
                .collect { invalidateDraw() }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val v = level.value
        if (v > 0f) {
            val palette = currentValueOf(LocalInkPalette)
            drawRect(palette.ink.copy(alpha = (if (palette.isDark) 0.09f else 0.07f) * v))
        }
    }
}
