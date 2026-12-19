package moe.boundless.ui.mint

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** The edge of a box a wash into the page colour is thickest at. */
public enum class PageEdge {
    Top,
    Bottom,
    Left,
    Right,
}

/**
 * Washes what the box holds into the page colour from [edge], for words laid over a cover. The wash covers the [reach] share of the box
 * nearest the edge: solid (at [strength]) for the first [hold] share, then clearing to nothing at [reach]. It draws over the box's
 * content, so put it on the box that has the picture, or on an empty box laid over it.
 */
public fun Modifier.fadeToPage(
    edge: PageEdge = PageEdge.Bottom,
    reach: Float = 0.55f,
    hold: Float = 0f,
    strength: Float = 0.92f,
): Modifier =
    drawWithCache {
        val stops =
            fadeStops(edge, reach, hold, strength)
                .map { (at, alpha) -> at to MintColors.Page.copy(alpha = alpha) }
                .toTypedArray()
        val brush =
            if (edge == PageEdge.Top || edge == PageEdge.Bottom) {
                Brush.verticalGradient(colorStops = stops)
            } else {
                Brush.horizontalGradient(colorStops = stops)
            }
        onDrawWithContent {
            drawContent()
            drawRect(brush)
        }
    }

/**
 * The stops of the wash from [edge], each as a place along the box (0 to 1) and the alpha of the page colour there. The wash is solid
 * at [strength] for the first [hold] share from the edge, clears to nothing at [reach], and stays clear beyond. The shares are held to
 * 0 to 1 with [hold] never past [reach], so any numbers give a wash that never runs backwards.
 */
internal fun fadeStops(
    edge: PageEdge,
    reach: Float,
    hold: Float,
    strength: Float,
): List<Pair<Float, Float>> {
    val far = reach.coerceIn(0f, 1f)
    val near = hold.coerceIn(0f, far)
    val full = strength.coerceIn(0f, 1f)
    return if (edge == PageEdge.Bottom || edge == PageEdge.Right) {
        listOf(0f to 0f, (1f - far) to 0f, (1f - near) to full, 1f to full)
    } else {
        listOf(0f to full, near to full, far to 0f, 1f to 0f)
    }
}

/**
 * A figure set large in the display face: a date, a count, a rank. It stays on one line, and its line is as tall as its digits, so a
 * row of figures sits on a baseline the eye can follow.
 */
@Composable
public fun MintNumeral(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 64.sp,
    color: Color = MintColors.Bone,
) {
    BasicText(
        text,
        modifier,
        style =
            MintType.display(LocalMintFonts.current).copy(fontSize = size, color = color).let { base ->
                // A figure in the accent takes the icons' metal.
                val metal = if (color == LocalMintAccent.current) mintMetalBrush(color) else null
                if (metal != null) base.copy(brush = metal) else base
            },
        maxLines = 1,
        softWrap = false,
    )
}
