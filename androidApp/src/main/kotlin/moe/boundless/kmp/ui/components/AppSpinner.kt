package moe.boundless.kmp.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.ProgressStyle
import moe.boundless.kmp.ui.panel.ProgressTracks
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val TURN_MS = 900

// A wavy ring turns slower and its wave drifts slowly along the arc, so the wiggle reads as calm and never churns.
private const val WAVY_TURN_MS = 1700
private const val WAVE_DRIFT_MS = 3200
private const val TRACK_SHARE = 0.55f
private const val SWELL_MS = 1440
private const val MIN_SWEEP = 70f
private const val MAX_SWEEP = 260f
private const val WAVES = 7f
private const val WAVE_LEAN = 0.4f
private const val WAVE_STEP_DEG = 6f
private const val WAVE_MIN_STEPS = 16
private const val MAX_STROKE_SHARE = 0.3f
private const val FULL_TURN = 360f
private const val DEGREES_TO_RADIANS = (PI / 180.0).toFloat()
private const val HALF = 2f
private val DefaultSize = 48.dp
private val DefaultStroke = 4.dp

/**
 * The loading spinner of the app: an arc that swells as it turns, as thick as Loading Indicator Weight says, bent into a wave
 * by the Wavy Loading Indicator Style. It stands where `CircularProgressIndicator` stood and takes the same size, color and
 * stroke, so a call site changes by its name alone.
 */
@Composable
internal fun AppSpinner(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    strokeWidth: Dp = DefaultStroke,
) {
    val look = MaterialTheme.panel.look
    val tint = if (color == Color.Unspecified) MaterialTheme.colorScheme.primary else color
    val wavy = look.progressStyle == ProgressStyle.Wavy
    val weight = look.progressWeight.factor
    val transition = rememberInfiniteTransition(label = "appSpinner")
    val turn by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(if (wavy) WAVY_TURN_MS else TURN_MS, easing = LinearEasing)),
        label = "turn",
    )
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(WAVE_DRIFT_MS, easing = LinearEasing)),
        label = "drift",
    )
    val track = remember(look) { Color(look.surface.glassInk(ProgressTracks.TRACK_ALPHA)) }
    val swell by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(SWELL_MS, easing = LinearEasing), RepeatMode.Reverse),
        label = "swell",
    )
    Canvas(modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }.size(DefaultSize)) {
        val stroke = min(strokeWidth.toPx() * weight, size.minDimension * MAX_STROKE_SHARE)
        val sweep = MIN_SWEEP + (MAX_SWEEP - MIN_SWEEP) * swell
        val start = turn * FULL_TURN - 90f
        val radius = (size.minDimension - stroke) / 2f - if (wavy) stroke * WAVE_LEAN else 0f
        val center = Offset(size.width / 2f, size.height / 2f)
        val brushStyle = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (!wavy) {
            drawArc(
                color = tint,
                startAngle = start,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(size.width / 2f - radius, size.height / 2f - radius),
                size = Size(radius * 2f, radius * 2f),
                style = brushStyle,
            )
        } else {
            // The quiet round backdrop the wave rides on, as the straight bar has its straight track.
            drawCircle(track, radius = radius, center = center, style = Stroke(width = stroke * TRACK_SHARE))
            val path = Path()
            val steps = max(WAVE_MIN_STEPS, (sweep / WAVE_STEP_DEG).toInt())
            val sweepRadians = sweep * DEGREES_TO_RADIANS
            val phase = drift * FULL_TURN * DEGREES_TO_RADIANS
            for (step in 0..steps) {
                val share = step.toFloat() / steps
                val angle = (start + sweep * share) * DEGREES_TO_RADIANS
                // The pattern belongs to the arc, not to the screen, and fades to nothing at both ends, so the tail never wiggles.
                val taper = sin(PI.toFloat() * share)
                val lean = sin(sweepRadians * share * WAVES - phase) * stroke * WAVE_LEAN * taper
                val x = center.x + (radius + lean) * cos(angle)
                val y = center.y + (radius + lean) * sin(angle)
                if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, tint, style = brushStyle)
        }
    }
}
