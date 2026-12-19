package moe.boundless.kmp.ui.panel

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.GlassRecipe
import moe.boundless.core.model.design.ProgressStyle
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The numbers of the progress track (`library_continue_rail.dart`). Pure, so a test pins them. */
internal object ProgressTracks {
    /** The track is 4 dp high by default; the thin one over a cover is 3. */
    val height: Dp = 4.dp

    /** The thin track along the bottom of a cover or a history row. */
    val thinHeight: Dp = 3.dp

    /** The corner radius of the track and of its fill. */
    const val RADIUS_DP = 2f

    /** The alpha of the glass ink the unfilled track is drawn in. */
    const val TRACK_ALPHA = 0.18

    /** [fraction] as the fill takes it: clamped to 0 up to 1, and 0 for NaN. */
    fun clamp(fraction: Float): Float = if (fraction.isNaN()) 0f else fraction.coerceIn(0f, 1f)

    /** Whether a bar waves: the style asks for it, and the bar is a full one, not the thin track along a cover or a row. */
    fun waves(
        wavyStyle: Boolean,
        height: Dp,
        overCover: Boolean,
    ): Boolean = wavyStyle && !overCover && height >= this.height

    /** The width of the fill in a track [width] wide. */
    fun fillWidth(
        width: Float,
        fraction: Float,
    ): Float = width * clamp(fraction)
}

/**
 * A slim rounded bar filled with the accent up to [fraction] (0 to 1): the Library continue shelf and the History row. The
 * unfilled track is the glass ink at 18 percent, the fill the accent gradient of a selected control. [overCover] draws it for a
 * dark scrim over a cover, in the accent of a dark surface and a white track, whatever the app's own mode. The bar reports its
 * progress to a screen reader; a caller that already speaks the percent merges it away.
 *
 * A bar eases to a new fraction and never jumps. In the wavy style the fill is a gentle wave on a thin straight track, and the bar
 * is as tall as the wave needs, so nothing around it clips the crest; a bar over a cover or a thin one stays a plain pill, because a
 * wave along the edge of a picture only looks like a torn line.
 */
@Composable
internal fun ProgressTrack(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = ProgressTracks.height,
    overCover: Boolean = false,
) {
    val theme = MaterialTheme.panel
    val track =
        remember(theme, overCover) {
            if (overCover) {
                Color.White.copy(alpha = ProgressTracks.TRACK_ALPHA.toFloat())
            } else {
                Color(theme.look.surface.glassInk(ProgressTracks.TRACK_ALPHA))
            }
        }
    val stops =
        remember(theme, overCover) {
            val palette = if (overCover) AccentPalettes.forSurface(theme.look.accent, dark = true) else theme.look.accent
            GlassRecipe.selectionGradient(palette).map { Color(it) }
        }
    val target = ProgressTracks.clamp(fraction)
    val shown by animateFloatAsState(target, animationSpec = tween(FILL_EASE_MS, easing = FastOutSlowInEasing), label = "progressFill")
    val look = theme.look
    val weighted = height * look.progressWeight.factor
    val wavy = ProgressTracks.waves(look.progressStyle == ProgressStyle.Wavy, height, overCover)
    val phase = if (wavy) rememberWavePhase() else null
    Spacer(
        modifier
            .fillMaxWidth()
            .height(if (wavy) weighted * WAVE_LANE else weighted)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(target, 0f..1f) }
            .drawWithCache {
                val fill = ProgressTracks.fillWidth(size.width, shown)
                val brush = Brush.linearGradient(stops, start = Offset.Zero, end = Offset(max(fill, 1f), size.height))
                val sheen =
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = SHEEN_ALPHA), Color.Transparent),
                        endY =
                            size.height * 0.6f,
                    )
                onDrawBehind {
                    if (wavy) {
                        drawWavyBar(track, brush, fill, weighted.toPx(), phase?.value ?: 0f)
                    } else {
                        val radius = CornerRadius(min(size.height / 2f, ProgressTracks.RADIUS_DP.dp.toPx() * 2f))
                        drawRoundRect(color = track, cornerRadius = radius)
                        if (fill > 0f) {
                            val bar = Size(max(fill, size.height), size.height)
                            drawRoundRect(brush = brush, size = bar, cornerRadius = radius)
                            if (!overCover &&
                                size.height >= ProgressTracks.height.toPx()
                            ) {
                                drawRoundRect(brush = sheen, size = bar, cornerRadius = radius)
                            }
                        }
                    }
                }
            },
    )
}

/**
 * The same bar for work with no known length: a segment of the accent gradient slides across the track and wraps. It is never wavy, so
 * a strip that only says "busy" stays quiet, and it holds still when animators are off like every other bar.
 */
@Composable
internal fun IndeterminateTrack(
    modifier: Modifier = Modifier,
    height: Dp = ProgressTracks.height,
) {
    val theme = MaterialTheme.panel
    val track = remember(theme) { Color(theme.look.surface.glassInk(ProgressTracks.TRACK_ALPHA)) }
    val stops = remember(theme) { GlassRecipe.selectionGradient(theme.look.accent).map { Color(it) } }
    val slide =
        rememberInfiniteTransition(label = "indeterminateTrack").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(SLIDE_MS, easing = LinearEasing)),
            label = "slide",
        )
    Spacer(
        modifier
            .fillMaxWidth()
            .height(height * theme.look.progressWeight.factor)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }
            .drawWithCache {
                val radius = CornerRadius(min(size.height / 2f, ProgressTracks.RADIUS_DP.dp.toPx() * 2f))
                val length = size.width * SLIDE_SHARE
                onDrawBehind {
                    drawRoundRect(color = track, cornerRadius = radius)
                    val left = -length + (size.width + length) * slide.value
                    val from = max(left, 0f)
                    val to = min(left + length, size.width)
                    if (to > from) {
                        val brush = Brush.linearGradient(stops, start = Offset(from, 0f), end = Offset(max(to, from + 1f), size.height))
                        drawRoundRect(brush = brush, topLeft = Offset(from, 0f), size = Size(to - from, size.height), cornerRadius = radius)
                    }
                }
            },
    )
}

private const val SLIDE_MS = 1300
private const val SLIDE_SHARE = 0.35f

private const val FILL_EASE_MS = 320
private const val SHEEN_ALPHA = 0.22f
private const val WAVE_LANE = 2.6f
private const val WAVE_LEAN = 0.5f
private const val WAVE_LENGTH_BARS = 9f
private const val WAVE_MIN_DP = 22f
private const val WAVE_POINTS_PER_LENGTH = 12f
private const val WAVE_MIN_STEP_PX = 2f
private const val WAVE_TURN_MS = 4800
private const val TRACK_SHARE = 0.55f

// How much of the wave's length a fill needs before the wave leans its full height; shorter than that it is a flat pill that grows into a wave.
private const val WAVE_RAMP_LENGTHS = 1.5f

// The wave settles into the straight track over this many wavelengths before the fill ends, so the tip never wiggles.
private const val WAVE_TIP_LENGTHS = 1.2f

/**
 * Where the wave is in its cycle, 0 up to 1 and round again, as a state read only while drawing: the bar is redrawn at the display
 * rate, so the wave glides and never steps. A cycle takes [WAVE_TURN_MS], slow enough to read as calm.
 */
@Composable
private fun rememberWavePhase(): State<Float> {
    val transition = rememberInfiniteTransition(label = "wavyBar")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(WAVE_TURN_MS, easing = LinearEasing)),
        label = "wavePhase",
    )
}

// A thin straight track the full width, and over its first [fill] pixels a wave as thick as the bar. The wave leans in over the first
// stretch, so a bar that has only just begun reads as a pill and not as a squiggle, and it stays inside the lane the bar was given.
private fun DrawScope.drawWavyBar(
    track: Color,
    brush: Brush,
    fill: Float,
    thickness: Float,
    cycle: Float,
) {
    val mid = size.height / 2f
    val trackThickness = thickness * TRACK_SHARE
    drawLine(
        track,
        Offset(trackThickness / 2f, mid),
        Offset(size.width - trackThickness / 2f, mid),
        strokeWidth = trackThickness,
        cap = StrokeCap.Round,
    )
    if (fill <= 0f) return
    val wavelength = max(thickness * WAVE_LENGTH_BARS, WAVE_MIN_DP.dp.toPx())
    val ramp = (fill / (wavelength * WAVE_RAMP_LENGTHS)).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    val lean = thickness * WAVE_LEAN * ramp
    val start = thickness / 2f
    val end = max(start, fill - thickness / 2f)
    val phase = cycle * 2f * PI.toFloat()
    val stepPx = max(WAVE_MIN_STEP_PX, wavelength / WAVE_POINTS_PER_LENGTH)
    val tip = wavelength * WAVE_TIP_LENGTHS

    // The wave eases into the straight line at the tip of the fill, so the leading edge sits still on the track.
    fun leanAt(x: Float): Float {
        val room = ((end - x) / tip).coerceIn(0f, 1f)
        return lean * room * room * (3f - 2f * room)
    }
    val path = Path()
    var x = start
    path.moveTo(x, mid + sin(x / wavelength * 2f * PI.toFloat() - phase) * leanAt(x))
    while (x < end) {
        x = min(end, x + stepPx)
        path.lineTo(x, mid + sin(x / wavelength * 2f * PI.toFloat() - phase) * leanAt(x))
    }
    drawPath(path, brush, style = Stroke(width = thickness, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun ProgressTrackPreview() =
    PreviewLooks {
        Column(Modifier.padding(24.dp)) {
            ProgressTrack(fraction = 0.62f)
            Spacer(Modifier.height(12.dp))
            ProgressTrack(fraction = 0.1f, height = ProgressTracks.thinHeight)
            Spacer(Modifier.height(12.dp))
            ProgressTrack(fraction = 0.9f, overCover = true)
        }
    }
