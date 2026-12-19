package moe.boundless.kmp.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.PanelRadii

/** The five radii of the squarish scale (design 3.4). */
internal enum class PanelRadius(
    private val normal: Double,
) {
    /** Pills, tags, the segment thumb, badges. */
    Pill(PanelRadii.PILL),

    /** Buttons, inputs, tabs, chapter rows. */
    Button(PanelRadii.BUTTON),

    /** Setting groups, notes, covers in Normal, the history card. */
    Tile(PanelRadii.TILE),

    /** The panel card, sheets, the grid ground. */
    Card(PanelRadii.CARD),

    /** CTA blocks. */
    Big(PanelRadii.BIG),
    ;

    /** The radius in dp: the Normal one, or `r * 3 + 8` in Liquid Glass. */
    fun radiusDp(liquidGlass: Boolean): Double = if (liquidGlass) PanelRadii.glassRadius(normal) else normal
}

/**
 * The corner shapes of one look. Liquid Glass is continuous corners on Apple; Compose has no superellipse, so it draws the
 * same radii as plain rounded corners, which design 3.4 accepts.
 */
@Immutable
internal class PanelShapes(
    liquidGlass: Boolean,
) {
    /** [PanelRadius.Pill]. */
    val pill: RoundedCornerShape = shape(PanelRadius.Pill, liquidGlass)

    /** [PanelRadius.Button]. */
    val button: RoundedCornerShape = shape(PanelRadius.Button, liquidGlass)

    /** [PanelRadius.Tile]. */
    val tile: RoundedCornerShape = shape(PanelRadius.Tile, liquidGlass)

    /** [PanelRadius.Card]. */
    val card: RoundedCornerShape = shape(PanelRadius.Card, liquidGlass)

    /** [PanelRadius.Big]. */
    val big: RoundedCornerShape = shape(PanelRadius.Big, liquidGlass)

    /** A poster cover: the tile radius in Normal, a fixed 16 in Liquid Glass. */
    val cover: RoundedCornerShape = RoundedCornerShape((if (liquidGlass) PanelRadii.COVER_GLASS else PanelRadii.TILE).dp)

    /** The M3 slots: extra small to extra large are pill, button, tile, card and big. */
    val material: Shapes = Shapes(extraSmall = pill, small = button, medium = tile, large = card, extraLarge = big)

    private fun shape(
        radius: PanelRadius,
        liquidGlass: Boolean,
    ): RoundedCornerShape = RoundedCornerShape(radius.radiusDp(liquidGlass).dp)
}
