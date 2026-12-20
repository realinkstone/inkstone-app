package app.inkstone.ui.ink

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A seal stroke turning on a hairline ring, while something loads. */
@Composable
public fun InkLoader(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
) {
    val c = Ink.colors
    val turn = rememberInfiniteTransition(label = "inkLoader")
    val angle by turn.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "angle")
    val sweep by turn.animateFloat(40f, 250f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "sweep")
    Canvas(modifier.size(size).semantics { contentDescription = "Loading" }) {
        val stroke = this.size.minDimension * 0.11f
        val inset = stroke / 2
        val box = Size(this.size.width - stroke, this.size.height - stroke)
        drawArc(c.hairline, 0f, 360f, useCenter = false, topLeft = Offset(inset, inset), size = box, style = Stroke(stroke))
        drawArc(
            c.seal,
            angle,
            sweep,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = box,
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

/** The loader and a few quiet words beside it: "Reading the catalog". */
@Composable
public fun InkLoading(
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        InkLoader()
        BasicText(text, style = InkText.small(), maxLines = 1)
    }
}
