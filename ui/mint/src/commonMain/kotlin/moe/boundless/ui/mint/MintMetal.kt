package moe.boundless.ui.mint

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp

/** The polished metal of the app icons in [color], top to foot: a bright crown, the colour, a dark band, a lift at the foot. */
public fun mintMetalStops(color: Color): Array<Pair<Float, Color>> {
    val white = Color(0xFFFFFAF0)
    val dark = Color(color.red * 0.42f, color.green * 0.42f, color.blue * 0.42f)
    return arrayOf(
        0f to lerp(color, white, 0.62f),
        0.28f to lerp(color, white, 0.18f),
        0.5f to color,
        0.66f to dark,
        0.84f to lerp(color, white, 0.08f),
        1f to lerp(color, dark, 0.35f),
    )
}

private val Sheen = Color(0xFFFFF8EA)

/** A disc of [color] in the icons' metal, with a soft highlight and a thin rim; [flat] draws the plain colour, as Bone's icon is. */
public fun Modifier.mintMetalDisc(
    color: Color,
    flat: Boolean = false,
): Modifier =
    drawBehind {
        val r = size.minDimension / 2
        if (flat) {
            drawCircle(color, r)
            return@drawBehind
        }
        drawCircle(Brush.linearGradient(*mintMetalStops(color), start = Offset.Zero, end = Offset(size.width * 0.35f, size.height)), r)
        drawCircle(
            Brush.radialGradient(
                listOf(Sheen.copy(alpha = 0.75f), Sheen.copy(alpha = 0f)),
                Offset(size.width * 0.34f, size.height * 0.24f),
                size.minDimension * 0.42f,
            ),
            r,
        )
        val rim = density
        drawCircle(
            Brush.verticalGradient(0f to Sheen.copy(alpha = 0.7f), 0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f)),
            r - rim / 2,
            style = Stroke(rim),
        )
    }

/**
 * The icons' metal in [color] for big type: each glyph run shaded top to foot as the app icon letter is. Bone, which has no metal, stays
 * flat; so does any colour but an accent.
 */
public fun mintMetalBrush(color: Color): Brush? {
    if (color == MintColors.Bone) return null
    val stops = mintMetalStops(color)
    return object : ShaderBrush() {
        override fun createShader(size: Size): Shader =
            LinearGradientShader(
                Offset.Zero,
                Offset(size.width * 0.35f, size.height),
                stops.map { it.second },
                stops.map { it.first },
            )
    }
}
