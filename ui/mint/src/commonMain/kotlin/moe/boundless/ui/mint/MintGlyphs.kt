package moe.boundless.ui.mint

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp

/** The tab marks of the app: thin strokes on a 24 grid, one family with the Mint type. Tinted where they are drawn. */
public object MintGlyphs {
    public val Library: ImageVector =
        glyph("Library") {
            // An open book: two pages curving off the spine.
            moveTo(12f, 7f)
            curveTo(10f, 5.4f, 7f, 4.9f, 3.5f, 5.4f)
            lineTo(3.5f, 18.4f)
            curveTo(7f, 17.9f, 10f, 18.4f, 12f, 20f)
            curveTo(14f, 18.4f, 17f, 17.9f, 20.5f, 18.4f)
            lineTo(20.5f, 5.4f)
            curveTo(17f, 4.9f, 14f, 5.4f, 12f, 7f)
            close()
            moveTo(12f, 7f)
            lineTo(12f, 20f)
        }

    public val Browse: ImageVector =
        glyph("Browse") {
            circle(12f, 12f, 8.5f)
            moveTo(15.5f, 8.5f)
            lineTo(13.2f, 13.2f)
            lineTo(8.5f, 15.5f)
            lineTo(10.8f, 10.8f)
            close()
        }

    public val Search: ImageVector =
        glyph("Search") {
            circle(10.5f, 10.5f, 6.5f)
            moveTo(15.3f, 15.3f)
            lineTo(20f, 20f)
        }

    public val History: ImageVector =
        glyph("History") {
            // A clock that turns back: the ring opens at the top left where the arrow sits.
            moveTo(5.2f, 8.2f)
            arcTo(8f, 8f, 0f, true, true, 4f, 12f)
            moveTo(3.2f, 5f)
            lineTo(5.2f, 8.2f)
            lineTo(8.6f, 7f)
            moveTo(12f, 7.5f)
            lineTo(12f, 12f)
            lineTo(15f, 14f)
        }

    public val Updates: ImageVector =
        glyph("Updates") {
            // A four point spark.
            moveTo(12f, 3.5f)
            curveTo(12.6f, 9f, 15f, 11.4f, 20.5f, 12f)
            curveTo(15f, 12.6f, 12.6f, 15f, 12f, 20.5f)
            curveTo(11.4f, 15f, 9f, 12.6f, 3.5f, 12f)
            curveTo(9f, 11.4f, 11.4f, 9f, 12f, 3.5f)
            close()
        }

    public val Upcoming: ImageVector =
        glyph("Upcoming") {
            moveTo(4.5f, 6.5f)
            lineTo(19.5f, 6.5f)
            lineTo(19.5f, 19.5f)
            lineTo(4.5f, 19.5f)
            close()
            moveTo(4.5f, 10.5f)
            lineTo(19.5f, 10.5f)
            moveTo(8.5f, 4f)
            lineTo(8.5f, 8f)
            moveTo(15.5f, 4f)
            lineTo(15.5f, 8f)
        }

    public val Stats: ImageVector =
        glyph("Stats") {
            moveTo(5.5f, 19.5f)
            lineTo(5.5f, 13f)
            moveTo(10f, 19.5f)
            lineTo(10f, 9f)
            moveTo(14.5f, 19.5f)
            lineTo(14.5f, 11.5f)
            moveTo(19f, 19.5f)
            lineTo(19f, 5f)
        }

    public val Community: ImageVector =
        glyph("Community") {
            circle(9f, 9f, 3.2f)
            circle(16.5f, 10f, 2.6f)
            moveTo(3.5f, 19f)
            curveTo(4.2f, 15.6f, 6.3f, 14f, 9f, 14f)
            curveTo(11.7f, 14f, 13.8f, 15.6f, 14.5f, 19f)
            moveTo(15.2f, 14.6f)
            curveTo(18f, 14.2f, 19.9f, 15.8f, 20.5f, 18.5f)
        }

    public val More: ImageVector =
        glyph("More") {
            circle(5.5f, 12f, 0.9f)
            circle(12f, 12f, 0.9f)
            circle(18.5f, 12f, 0.9f)
        }

    private fun glyph(
        name: String,
        draw: PathBuilder.() -> Unit,
    ): ImageVector =
        ImageVector
            .Builder(name, 24.dp, 24.dp, 24f, 24f)
            .path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = draw,
            ).build()

    private fun PathBuilder.circle(
        x: Float,
        y: Float,
        r: Float,
    ) {
        moveTo(x - r, y)
        arcTo(r, r, 0f, true, true, x + r, y)
        arcTo(r, r, 0f, true, true, x - r, y)
        close()
    }
}

/** [glyph] in [tint], at the size of [modifier]. */
@Composable
public fun MintGlyph(
    glyph: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Image(rememberVectorPainter(glyph), contentDescription = null, modifier = modifier, colorFilter = ColorFilter.tint(tint))
}
