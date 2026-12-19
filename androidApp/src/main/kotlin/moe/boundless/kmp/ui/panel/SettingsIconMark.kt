package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.Hsl
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The colors of one row mark: the rim, the core and the two ends of the lit glyph, as ARGB. */
@Immutable
internal class MarkPalette(
    /** The rim at the top edge. */
    val rimTop: Int,
    /** The rim at the bottom edge. */
    val rimBottom: Int,
    /** The core at its lit center. */
    val coreCenter: Int,
    /** The core at its edge. */
    val coreEdge: Int,
    /** The glyph at its top left. */
    val glyphStart: Int,
    /** The glyph at its bottom right. */
    val glyphEnd: Int,
)

/** The numbers of the etched row mark of Liquid Glass (`SettingsIconMark`). Pure, so a test pins them. */
internal object SettingsIconMarks {
    /** The side the mark is drawn at in a row. */
    const val DESIGN_DP = 30f

    /** The corner radius at that side. */
    const val RADIUS_DP = 10f

    /** The ring between the rim and the core. */
    const val RIM_DP = 1f

    /** The glyph at that side. */
    const val GLYPH_DP = 16f

    /** The core's radial gradient is centered this far below the middle, as a fraction of half its height. */
    const val CORE_CENTER_SHIFT = 0.25f

    /** The core's radial gradient radius, as a fraction of its side. */
    const val CORE_RADIUS = 0.95f

    /** How far the second glyph stop moves in lightness: lighter on dark, darker on light. */
    fun lightnessShift(dark: Boolean): Double = if (dark) 0.22 else -0.14

    /** The lightest the second glyph stop gets. */
    const val LIGHTNESS_MAX = 0.9

    /** The colors for a mark of [color] on a dark or light surface. */
    fun palette(
        color: Int,
        dark: Boolean,
    ): MarkPalette {
        val hsl = Argb.toHsl(color)
        val lightness = (hsl.lightness + lightnessShift(dark)).coerceIn(0.0, LIGHTNESS_MAX)
        val shifted = Argb.fromHsl(Hsl(hsl.hue, hsl.saturation, lightness, hsl.alpha))
        return if (dark) {
            MarkPalette(
                rimTop = Argb.withAlpha(Argb.BLACK, 0.55),
                rimBottom = Argb.withAlpha(Argb.WHITE, 0.16),
                coreCenter = Argb.withAlpha(color, 0.26),
                coreEdge = Argb.withAlpha(Argb.BLACK, 0.32),
                glyphStart = shifted,
                glyphEnd = color,
            )
        } else {
            MarkPalette(
                rimTop = Argb.withAlpha(Argb.BLACK, 0.16),
                rimBottom = Argb.withAlpha(Argb.WHITE, 0.90),
                coreCenter = Argb.withAlpha(color, 0.16),
                coreEdge = Argb.withAlpha(color, 0.04),
                glyphStart = color,
                glyphEnd = shifted,
            )
        }
    }
}

/**
 * The row mark of Liquid Glass: a rounded square etched into the glass, its rim shadowed above and lit below, its glyph lit in a
 * gradient of the row's own [color]. [content] replaces the glyph. [size] scales every part together, so an empty state can use
 * the same mark at tile size. Decorative: a screen reader skips it.
 */
@Composable
internal fun SettingsIconMark(
    icon: ImageVector?,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = SettingsIconMarks.DESIGN_DP.dp,
    content: (@Composable BoxScope.() -> Unit)? = null,
) {
    val theme = MaterialTheme.panel
    val palette = remember(color, theme.isDark) { SettingsIconMarks.palette(color.toArgb(), theme.isDark) }
    val glyph = size * (SettingsIconMarks.GLYPH_DP / SettingsIconMarks.DESIGN_DP)
    Box(
        modifier = modifier.size(size).markBody(palette),
        contentAlignment = Alignment.Center,
    ) {
        when {
            content != null -> content()
            icon != null -> GradientGlyph(icon, palette, glyph)
        }
    }
}

/** The rim and the core of a mark, drawn behind its glyph. Shapes and brushes are built when the size changes. */
private fun Modifier.markBody(palette: MarkPalette): Modifier =
    drawWithCache {
        val unit = this.size.width / SettingsIconMarks.DESIGN_DP
        val rim = SettingsIconMarks.RIM_DP * unit
        val outerRadius = CornerRadius(SettingsIconMarks.RADIUS_DP * unit)
        val innerRadius = CornerRadius((SettingsIconMarks.RADIUS_DP - SettingsIconMarks.RIM_DP) * unit)
        val innerSize = Size(this.size.width - rim * 2, this.size.height - rim * 2)
        val rimBrush = Brush.verticalGradient(listOf(Color(palette.rimTop), Color(palette.rimBottom)))
        val coreBrush =
            Brush.radialGradient(
                colors = listOf(Color(palette.coreCenter), Color(palette.coreEdge)),
                center = Offset(this.size.width / 2f, rim + innerSize.height / 2f * (1f + SettingsIconMarks.CORE_CENTER_SHIFT)),
                radius = innerSize.minDimension * SettingsIconMarks.CORE_RADIUS,
            )
        onDrawBehind {
            drawRoundRect(brush = rimBrush, cornerRadius = outerRadius)
            drawRoundRect(brush = coreBrush, topLeft = Offset(rim, rim), size = innerSize, cornerRadius = innerRadius)
        }
    }

/** A glyph painted white, then filled with the palette's two stops where it is opaque. */
@Composable
private fun GradientGlyph(
    icon: ImageVector,
    palette: MarkPalette,
    size: Dp,
) {
    val painter = rememberVectorPainter(icon)
    Image(
        painter = painter,
        contentDescription = null,
        colorFilter = ColorFilter.tint(Color.White),
        modifier =
            Modifier
                .size(size)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val brush =
                        Brush.linearGradient(
                            colors = listOf(Color(palette.glyphStart), Color(palette.glyphEnd)),
                            start = Offset.Zero,
                            end = Offset(this.size.width, this.size.height),
                        )
                    onDrawWithContent {
                        drawContent()
                        drawRect(brush = brush, blendMode = BlendMode.SrcIn)
                    }
                },
    )
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun SettingsIconMarkPreview() =
    PreviewLooks {
        Row(Modifier.padding(24.dp)) {
            SettingsIconMark(icon = Icons.Outlined.Palette, color = Color(0xFF4B3AED))
            SettingsIconMark(icon = Icons.Outlined.Notifications, color = Color(0xFFD62828), modifier = Modifier.padding(start = 16.dp))
            SettingsIconMark(
                icon = Icons.Outlined.Palette,
                color = Color(0xFF12A37E),
                size = 64.dp,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
    }
