package moe.boundless.ui.mint

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser

// The Reader R of brand-assets/mint/icons/reader-icon.svg in its 1024 grid, and its box.
private const val R_PATH =
    "M222.23 747.52L222.23 275.11L631.48 275.11Q684.35 275.11 719.71 297.08Q755.07 319.05 772.93 354.76Q790.78 390." +
        "46 790.78 431.66Q790.78 479.04 769.84 515.78Q748.89 552.51 708.38 574.48L801.77 747.52L610.19 747.52L538.78 59" +
        "9.89L391.84 599.89L391.84 747.52ZM391.84 482.47L571.74 482.47Q590.96 482.47 604.01 470.46Q617.06 458.44 617.06" +
        " 437.16Q617.06 422.74 610.88 412.78Q604.7 402.82 594.74 397.67Q584.78 392.52 571.74 392.52L391.84 392.52Z"
private const val R_LEFT = 222.23f
private const val R_TOP = 275.11f
private const val R_RIGHT = 801.77f
private const val R_BOTTOM = 747.52f

/** The app icon as the home screen shows it: the R in the metal of [color] on the ground, [flat] for Bone. */
@Composable
public fun MintAppIconTile(
    color: Color,
    flat: Boolean,
    modifier: Modifier = Modifier,
) {
    val path = remember { PathParser().parsePathString(R_PATH).toPath() }
    Canvas(modifier) {
        val corner = CornerRadius(size.width * 0.2237f)
        drawRoundRect(MintColors.Page, cornerRadius = corner)
        drawRoundRect(MintColors.Line, cornerRadius = corner, style = Stroke(density))
        val paint =
            if (flat) {
                Brush.linearGradient(listOf(color, color))
            } else {
                Brush.linearGradient(
                    *mintMetalStops(color),
                    start = Offset(R_LEFT, R_TOP),
                    end = Offset(R_LEFT + (R_RIGHT - R_LEFT) * 0.35f, R_BOTTOM),
                )
            }
        val k = size.width / 1024f
        scale(k, k, Offset.Zero) { drawPath(path, paint) }
    }
}
