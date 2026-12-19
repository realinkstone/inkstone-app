package moe.boundless.ui.mint

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * The round mark of selection, drawn over a cover: an accent disc with an ink tick when picked, a dark disc with a bone ring when it
 * can be. The cell around it says the state to a screen reader, so this draws only.
 */
@Composable
public fun MintCheck(
    picked: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
) {
    val accent = LocalMintAccent.current
    Canvas(modifier.size(size)) {
        if (picked) {
            drawCircle(accent)
            val tick = Path()
            tick.moveTo(this.size.width * 0.28f, this.size.height * 0.52f)
            tick.lineTo(this.size.width * 0.44f, this.size.height * 0.68f)
            tick.lineTo(this.size.width * 0.74f, this.size.height * 0.34f)
            drawPath(tick, MintColors.Ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        } else {
            drawCircle(MintColors.Page.copy(alpha = 0.55f))
            drawCircle(MintColors.Bone, radius = this.size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
        }
    }
}

/**
 * A progress line in the accent over a hairline track, [fraction] of the way (0 to 1). It is drawn on whole pixels, so a thin one is
 * never smeared over two rows. [overCover] gives the track a dark ground, for a bar laid on a cover.
 */
@Composable
public fun MintProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 2.dp,
    overCover: Boolean = false,
) {
    val accent = LocalMintAccent.current
    val done = fraction.coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .background(if (overCover) MintColors.Page.copy(alpha = 0.7f) else MintColors.Line)
            .drawBehind { drawRect(accent, Offset.Zero, Size((size.width * done).roundToInt().toFloat(), size.height)) },
    )
}

/** A progress ring in the accent over a hairline track, with [label] in the middle in mono (a percent, a count). */
@Composable
public fun MintRing(
    fraction: Float,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    label: String? = null,
    overCover: Boolean = false,
) {
    val accent = LocalMintAccent.current
    val done = fraction.coerceIn(0f, 1f)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = 2.5.dp.toPx()
            val inset = stroke / 2
            val arc = Size(this.size.width - stroke, this.size.height - stroke)
            if (overCover) drawCircle(MintColors.Page.copy(alpha = 0.7f))
            drawArc(MintColors.Line, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
            drawArc(accent, -90f, 360f * done, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Butt))
        }
        if (label != null) {
            BasicText(
                label,
                style = MintType.label(LocalMintFonts.current).copy(color = MintColors.Bone, fontSize = 9.sp, lineHeight = 11.sp),
            )
        }
    }
}

/**
 * A small word laid on a cover: a count, a score, a status, in mono, on the page colour. Square corners and no border, because a
 * badge is a label and not a pill. [accent] sets it in the reader's accent, for the one that says something is new.
 */
@Composable
public fun CoverTag(
    text: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
) {
    val fonts = LocalMintFonts.current
    val color = if (accent) LocalMintAccent.current else MintColors.Bone
    BasicText(
        text.mintCaps(),
        modifier
            .clip(RoundedCornerShape(2.dp))
            .background(MintColors.Page.copy(alpha = 0.86f))
            .padding(horizontal = 5.dp, vertical = 2.dp),
        style = MintType.label(fonts).copy(color = color, fontSize = 10.5.sp, lineHeight = 13.sp),
        maxLines = 1,
    )
}

/** A round play mark: a bone disc with an ink triangle, the one Mint uses to resume. */
@Composable
public fun MintPlayMark(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
) {
    Canvas(modifier.size(size).clip(CircleShape)) {
        drawCircle(MintColors.Bone)
        val side = this.size.width
        val triangle = Path()
        triangle.moveTo(side * 0.40f, side * 0.31f)
        triangle.lineTo(side * 0.70f, side * 0.50f)
        triangle.lineTo(side * 0.40f, side * 0.69f)
        triangle.close()
        drawPath(triangle, MintColors.Ink)
    }
}
