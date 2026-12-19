package moe.boundless.ui.app.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MonoLabel
import kotlin.math.roundToInt

/**
 * A slider in the Mint look: a hairline track, the accent up to the value and a bone knob. It follows the finger and calls
 * [onCommit] where it is let go, snapped to [step]. A vertical swipe over it still scrolls the page.
 */
@Composable
public fun SettingsSlider(
    value: Double,
    min: Double,
    max: Double,
    step: Double,
    onCommit: (Double) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onHeld: (Double?) -> Unit = {},
) {
    val accent = LocalMintAccent.current
    var held by remember { mutableStateOf<Double?>(null) }
    val commit by rememberUpdatedState(onCommit)
    val report by rememberUpdatedState(onHeld)
    val shown = (held ?: value).coerceIn(min, max)
    val share = if (max > min) ((shown - min) / (max - min)).toFloat() else 0f

    fun snap(raw: Double): Double {
        val stepped = if (step > 0) min + ((raw - min) / step).roundToInt() * step else raw
        return stepped.coerceIn(min, max)
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .semantics { role = Role.Button }
            .pointerInput(min, max, step, enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val pad = 9.dp.toPx()

                    fun at(x: Float): Double = snap(min + ((x - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f) * (max - min))
                    var last = at(down.position.x)
                    held = last
                    report(last)
                    val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    var done = false
                    if (slop != null) {
                        done =
                            horizontalDrag(slop.id) { change ->
                                change.consume()
                                last = at(change.position.x)
                                held = last
                                report(last)
                            }
                    } else {
                        done = currentEvent.changes.none { it.pressed }
                    }
                    held = null
                    report(null)
                    if (done) commit(last)
                }
            },
    ) {
        val pad = 9.dp.toPx()
        val y = size.height / 2
        val x = pad + (size.width - 2 * pad) * share
        drawLine(MintColors.Line, Offset(pad, y), Offset(size.width - pad, y), 1.dp.toPx())
        drawLine(accent, Offset(pad, y), Offset(x, y), 2.dp.toPx())
        drawCircle(MintColors.Bone, 8.dp.toPx(), Offset(x, y))
        drawCircle(accent, 8.dp.toPx(), Offset(x, y), style = Stroke(1.5.dp.toPx()))
    }
}

/** A slider with its [title] and the [valueText] of the value in force, which follows the finger. */
@Composable
public fun SettingsSliderRow(
    title: String,
    value: Double,
    min: Double,
    max: Double,
    step: Double,
    valueText: (Double) -> String,
    onCommit: (Double) -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    enabled: Boolean = true,
) {
    var held by remember { mutableStateOf<Double?>(null) }
    Column(modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MonoLabel(title, Modifier.weight(1f), if (enabled) MintColors.Body else MintColors.Dim)
            MonoLabel(valueText(held ?: value), color = MintColors.Bone)
        }
        if (note != null) MintBody(note, color = MintColors.Dim)
        SettingsSlider(value, min, max, step, onCommit, enabled = enabled, onHeld = { held = it })
    }
}
