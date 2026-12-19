package moe.boundless.ui.mint

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Which page Mint draws on: the default dark, a true black one whose pixels switch off, or a light paper one. */
public enum class MintShade { Dark, Black, Light }

/** One full set of Mint colours. [MintColors] reads the one in force. */
@Immutable
public data class MintPalette(
    val page: Color,
    val bone: Color,
    val dim: Color,
    val body: Color,
    val line: Color,
    val surface: Color,
    val raised: Color,
    val scrim: Color,
    val ink: Color,
    val inkSecondary: Color,
    val inkLabel: Color,
    val errorInk: Color,
) {
    public companion object {
        public val Dark: MintPalette =
            MintPalette(
                // Inkstone sumi: the warm black of the ink stone, paper cream for what matters (inkstone.web.app, 2026-12-19).
                page = Color(0xFF100E0B),
                bone = Color(0xFFF3ECDC),
                dim = Color(0xFF8A8172),
                body = Color(0xFFB3A995),
                line = Color(0x29F3ECDC),
                surface = Color(0xFF18150F),
                raised = Color(0xFF1F1B14),
                scrim = Color(0x66000000),
                ink = Color(0xFF100E0B),
                inkSecondary = Color(0xFF574F42),
                inkLabel = Color(0xFF6C6455),
                errorInk = Color(0xFFEF6A58),
            )

        public val Black: MintPalette = Dark.copy(page = Color(0xFF000000), surface = Color(0xFF0F0D0A), raised = Color(0xFF17140F))

        /** Paper and ink: the roles keep their meaning, so bone is the dark text here and ink the light one on a bone fill. */
        public val Light: MintPalette =
            MintPalette(
                // Inkstone paper: cream page, sumi ink.
                page = Color(0xFFF8F3E7),
                bone = Color(0xFF1A1712),
                dim = Color(0xFF6E6656),
                body = Color(0xFF4A4338),
                line = Color(0x241A1712),
                surface = Color(0xFFFFFCF4),
                raised = Color(0xFFFFFFFF),
                scrim = Color(0x33000000),
                ink = Color(0xFFF8F3E7),
                inkSecondary = Color(0xFFCFC6B3),
                inkLabel = Color(0xFFAEA592),
                errorInk = Color(0xFFA92E24),
            )

        public fun of(shade: MintShade): MintPalette =
            when (shade) {
                MintShade.Dark -> Dark
                MintShade.Black -> Black
                MintShade.Light -> Light
            }
    }
}

/** The shade in force for every Mint host of the process. Snapshot state, so a change redraws every screen that read a colour. */
public object MintShades {
    public var current: MintShade by mutableStateOf(MintShade.Dark)
    internal val palette: MintPalette get() = MintPalette.of(current)
}

/**
 * The Mint colours of the shade in force ([MintShades]): a neutral page, bone for what matters, and one accent kept for small marks.
 * The accent is the reader's own choice ([LocalMintAccent]); [Gold] is the default.
 */
public object MintColors {
    public val Page: Color get() = MintShades.palette.page
    public val Bone: Color get() = MintShades.palette.bone
    public val Dim: Color get() = MintShades.palette.dim
    public val Body: Color get() = MintShades.palette.body

    /** The Inkstone seal red, the default accent. The name stays Gold so every screen that reads it keeps working. */
    public val Gold: Color = Color(0xFFE0503F)
    public val Line: Color get() = MintShades.palette.line

    /** A solid surface where a fill is needed (a sheet, a menu, a cover that has not loaded), and the raised one over it. */
    public val Surface: Color get() = MintShades.palette.surface
    public val Raised: Color get() = MintShades.palette.raised

    /** What a sheet or a dialog dims the screen with, on top of the dim the platform dialog adds itself (60% on desktop and iOS). */
    public val Scrim: Color get() = MintShades.palette.scrim

    /** On a bone panel the roles invert. */
    public val Ink: Color get() = MintShades.palette.ink
    public val InkSecondary: Color get() = MintShades.palette.inkSecondary
    public val InkLabel: Color get() = MintShades.palette.inkLabel
    public val Error: Color = Color(0xFFB5342A)

    /** [Error] lifted for small words on the page, 4.5 to 1 on [Page]. */
    public val ErrorInk: Color get() = MintShades.palette.errorInk

    /** Fixed near black and bone, for words over a picture or a fill whatever the shade. */
    public val Night: Color = Color(0xFF100E0B)
    public val Paper: Color = Color(0xFFF8F3E7)
}

/** Spacing and sizes shared by every screen. */
public object MintMetrics {
    public val Gutter: Dp = 18.dp
    public val Hairline: Dp = 1.dp
    public val ButtonHeight: Dp = 54.dp
    public val ButtonKnob: Dp = 40.dp
    public val BarHeight: Dp = 56.dp
}

/** The one curve almost everything moves on, and the stagger of a headline's letters. */
public object MintMotion {
    public val Ease: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    public const val LETTER_STAGGER_MS: Int = 26
    public const val LETTER_MS: Int = 900
    public const val FADE_UP_MS: Int = 700
    public const val PRESS_MS: Int = 500
}

/** The accent in force: the one the reader picked, gold unless they changed it. */
public val LocalMintAccent: ProvidableCompositionLocal<Color> = staticCompositionLocalOf { MintColors.Gold }

/** The ink for words and marks on a fill of [color]: near black on a light fill, bone on a dark one. */
public fun mintInkOn(color: Color): Color = if (color.luminance() > 0.35f) MintColors.Night else MintColors.Paper

/** True on the desktop app (Mac, Windows): wide windows get desktop layouts. Phones and tablets keep false, so their layouts never change. */
public val LocalMintDesktop: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { false }

/** The window width from which a desktop page lays out for a desktop: two panes, more columns, no phone width column. */
public const val MINT_DESKTOP_WIDE_DP: Int = 1000

/**
 * No hover box, no ripple: Mint controls draw their own press and hover. Provided by [MintTheme] and the desktop window, so a plain
 * `clickable` never paints the stock grey rectangle under the pointer.
 */
public object MintNoIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = FocusRingNode(interactionSource)

    override fun equals(other: Any?): Boolean = other === this

    override fun hashCode(): Int = 0
}

/** Nothing under a press, but a bone ring around whatever has the keyboard focus, so a row or a disc can be tabbed to and seen. */
private class FocusRingNode(
    private val source: InteractionSource,
) : Modifier.Node(),
    DrawModifierNode {
    private var focused = false

    override fun onAttach() {
        coroutineScope.launch {
            val held = ArrayList<FocusInteraction.Focus>()
            source.interactions.collect { interaction ->
                when (interaction) {
                    is FocusInteraction.Focus -> {
                        held += interaction
                    }

                    is FocusInteraction.Unfocus -> {
                        held -= interaction.focus
                    }

                    else -> {}
                }
                val now = held.isNotEmpty()
                if (now != focused) {
                    focused = now
                    invalidateDraw()
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (!focused) return
        val width = 2.dp.toPx()
        val half = width / 2f
        drawRoundRect(
            color = MintColors.Bone,
            topLeft = Offset(half, half),
            size = Size(size.width - width, size.height - width),
            cornerRadius = CornerRadius(6.dp.toPx()),
            style = Stroke(width),
        )
    }
}
