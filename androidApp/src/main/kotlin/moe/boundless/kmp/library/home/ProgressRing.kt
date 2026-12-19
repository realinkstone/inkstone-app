package moe.boundless.kmp.library.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.kmp.ui.theme.panel

/**
 * The round progress badge of a cover (the Flutter `LibraryProgressRing`): a dark glass disc with a hairline rim, a pale track, the
 * accent arc for how far the reader is and the short readout inside. The arc eases to a new share and never jumps. The cover says the
 * progress to a screen reader, so the ring is silent.
 */
@Composable
internal fun ProgressRing(
    fraction: Float,
    text: String?,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val arc = remember(theme) { Color(theme.look.accent.tint) }
    val shown by animateFloatAsState(
        fraction.coerceIn(0f, 1f),
        animationSpec = tween(ProgressRings.EASE_MS, easing = FastOutSlowInEasing),
        label = "ringSweep",
    )
    val sweep = ProgressRings.sweep(shown)
    Box(modifier = modifier.size(ProgressRings.SIZE_DP.dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(ProgressRings.SIZE_DP.dp)) {
            drawCircle(Color.Black.copy(alpha = ProgressRings.DISC_ALPHA))
            drawCircle(
                Color.White.copy(alpha = ProgressRings.RIM_ALPHA),
                radius = size.minDimension / 2f - 0.5.dp.toPx(),
                style = Stroke(1.dp.toPx()),
            )
            val stroke = ProgressRings.STROKE_DP.dp.toPx()
            val inset = ProgressRings.INSET_DP.dp.toPx() + stroke / 2
            val box = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(
                Color.White.copy(alpha = ProgressRings.TRACK_ALPHA),
                0f,
                360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = box,
                style = Stroke(stroke),
            )
            if (sweep > 0f) {
                drawArc(
                    arc,
                    -90f,
                    sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = box,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        if (text != null) {
            Text(
                text = text,
                style =
                    TextStyle(
                        fontFamily = theme.typography.family,
                        color = Color.White,
                        fontSize = ProgressRings.TEXT_SP.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        fontFeatureSettings = "tnum",
                    ),
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier.padding(ProgressRings.TEXT_PAD_DP.dp),
            )
        }
    }
}

/** The numbers of the progress ring, pure so a test pins them. */
internal object ProgressRings {
    const val SIZE_DP = 30
    const val STROKE_DP = 3
    const val INSET_DP = 3
    const val TEXT_SP = 8
    const val TEXT_PAD_DP = 5
    const val DISC_ALPHA = 0.58f
    const val RIM_ALPHA = 0.14f
    const val TRACK_ALPHA = 0.26f
    const val EASE_MS = 360

    /** The gap between the ring and the chips it rides over, in dp. */
    const val RIDE_DP = 24

    /** The arc of [fraction] in degrees, held to a full turn. */
    fun sweep(fraction: Float): Float = fraction.coerceIn(0f, 1f) * 360f
}
