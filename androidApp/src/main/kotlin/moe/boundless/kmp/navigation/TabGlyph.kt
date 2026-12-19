package moe.boundless.kmp.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AccessTimeFilled
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import moe.boundless.core.model.navigation.AppTab

/** The Flutter `Curves.easeOutBack`: past the end for a moment, then back. */
private val EaseOutBack = CubicBezierEasing(0.175f, 0.885f, 0.32f, 1.275f)

private const val ARRIVAL_MS = 480
private const val VIEW_BOX = 24f
private const val STROKE = 1.9f
private const val SCALE_FLOOR = 0.86f

/** The pose of a glyph at rest in the bar, a plain outline "off the page". */
private const val REST = 0f

// The tabs drawn as strokes, which pop as they arrive; the others cross-fade whole glyphs and keep their size.
private val POPPING_TABS = setOf(AppTab.Browse, AppTab.Search, AppTab.More)

/**
 * One tab glyph (the Flutter `AnimatedTabIcon`), drawn by the desktop sidebar. It is a plain outline while [selected] is false and
 * plays its own small arrival the moment it is composed selected: the library's cover opens, the compass needle fills, the lens
 * fills, the clock face fills and the three dots fill solid.
 */
@Composable
internal fun TabGlyph(
    tab: AppTab,
    selected: Boolean,
    tint: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    /** Paints the glyph with this brush instead of the flat [tint], so the selected tab follows the accent gradient. */
    brush: Brush? = null,
) {
    var progress by remember { mutableFloatStateOf(REST) }
    LaunchedEffect(selected) {
        if (!selected) {
            progress = REST
            return@LaunchedEffect
        }
        Animatable(REST).animateTo(1f, tween(ARRIVAL_MS, easing = EaseOutBack)) { progress = value }
    }
    // The tabs that cross-fade two whole glyphs keep their size. The drawn ones pop a little as they arrive.
    val pops = selected && tab in POPPING_TABS
    Box(
        modifier =
            modifier
                .size(size)
                .graphicsLayer {
                    val grow = if (pops) SCALE_FLOOR + (1f - SCALE_FLOOR) * progress else 1f
                    scaleX = grow
                    scaleY = grow
                    // The glyph is drawn on its own layer so the brush can colour exactly what it covers.
                    if (brush != null) compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                }.then(
                    if (brush == null) {
                        Modifier
                    } else {
                        Modifier.drawWithContent {
                            drawContent()
                            drawRect(brush, blendMode = androidx.compose.ui.graphics.BlendMode.SrcAtop)
                        }
                    },
                ),
    ) {
        when (tab) {
            AppTab.Library -> {
                CrossFade(Icons.Outlined.AutoStories, Icons.Filled.AutoStories, tint, size) { progress }
            }

            AppTab.History -> {
                CrossFade(Icons.Filled.AccessTime, Icons.Filled.AccessTimeFilled, tint, size) { progress }
            }

            AppTab.Browse -> {
                Canvas(Modifier.size(size)) { drawCompass(tint) { progress } }
            }

            AppTab.Search -> {
                Canvas(Modifier.size(size)) { drawLens(tint) { progress } }
            }

            AppTab.More -> {
                Canvas(Modifier.size(size)) { drawDots(tint) { progress } }
            }

            AppTab.Updates, AppTab.Upcoming, AppTab.Stats, AppTab.Community -> {
                CrossFade(tab.icon(selected = false), tab.icon(selected = true), tint, size) { progress }
            }
        }
    }
}

// Two full glyphs laid over each other and traded by opacity: nothing moves, so nothing can land in the wrong place.
@Composable
private fun CrossFade(
    rest: androidx.compose.ui.graphics.vector.ImageVector,
    open: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    size: Dp,
    progress: () -> Float,
) {
    Icon(
        rest,
        contentDescription = null,
        tint = tint,
        modifier =
            Modifier.size(size).graphicsLayer {
                alpha =
                    (1f - progress()).coerceIn(0f, 1f)
            },
    )
    Icon(open, contentDescription = null, tint = tint, modifier = Modifier.size(size).graphicsLayer { alpha = progress().coerceIn(0f, 1f) })
}

private val COMPASS_CENTER = Offset(12f, 12f)
private const val COMPASS_RADIUS = 9.25f

// The needle runs from the lower left to the upper right, a kite across the middle of the ring.
private val COMPASS_NEEDLE =
    Path().apply {
        moveTo(16.4f, 7.6f)
        lineTo(13.9f, 13.9f)
        lineTo(7.6f, 16.4f)
        lineTo(10.1f, 10.1f)
        close()
    }

// A ring with a needle through it, as the Apple tab bar draws browse. The needle is an outline at rest and fills solid when selected.
private fun DrawScope.drawCompass(
    tint: Color,
    progress: () -> Float,
) {
    val p = progress().coerceIn(0f, 1f)
    scale(size.width / VIEW_BOX, pivot = Offset.Zero) {
        val stroke = Stroke(STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawCircle(tint, COMPASS_RADIUS, COMPASS_CENTER, style = stroke)
        if (p < 1f) drawPath(COMPASS_NEEDLE, tint.copy(alpha = tint.alpha * (1f - p)), style = stroke)
        if (p > 0f) drawPath(COMPASS_NEEDLE, tint.copy(alpha = tint.alpha * p), style = Fill)
    }
}

private val LENS_CENTER = Offset(10.5f, 10.5f)
private const val LENS_RADIUS = 6f

// The lens fills from the bottom up; the handle sits wholly outside the lens, so the fill never meets it.
private fun DrawScope.drawLens(
    tint: Color,
    progress: () -> Float,
) {
    val p = progress()
    scale(size.width / VIEW_BOX, pivot = Offset.Zero) {
        if (p > 0f) {
            val clip =
                Path().apply {
                    addOval(
                        androidx.compose.ui.geometry
                            .Rect(LENS_CENTER, LENS_RADIUS),
                    )
                }
            clipPath(clip) {
                val filled = LENS_RADIUS * 2f * p
                drawRect(
                    tint,
                    Offset(LENS_CENTER.x - LENS_RADIUS, LENS_CENTER.y + LENS_RADIUS - filled),
                    Size(LENS_RADIUS * 2f, filled),
                    style = Fill,
                )
            }
        }
        val stroke = Stroke(STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawCircle(tint, LENS_RADIUS, LENS_CENTER, style = stroke)
        drawLine(tint, Offset(15f, 15f), Offset(19.5f, 19.5f), STROKE, StrokeCap.Round)
    }
}

private const val DOT_RADIUS = 2.4f
private const val DOT_OUTLINE = 1.6f
private val DOT_XS = listOf(4f, 12f, 20f)

// Three hollow rings at rest, traded by opacity for three solid dots once selected.
private fun DrawScope.drawDots(
    tint: Color,
    progress: () -> Float,
) {
    val p = progress().coerceIn(0f, 1f)
    scale(size.width / VIEW_BOX, pivot = Offset.Zero) {
        for (x in DOT_XS) {
            val center = Offset(x, 12f)
            if (p < 1f) drawCircle(tint.copy(alpha = tint.alpha * (1f - p)), DOT_RADIUS, center, style = Stroke(DOT_OUTLINE))
            if (p > 0f) drawCircle(tint.copy(alpha = tint.alpha * p), DOT_RADIUS, center, style = Fill)
        }
    }
}
