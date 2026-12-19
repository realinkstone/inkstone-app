package moe.boundless.ui.mint

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A section heading inside a sheet: mono caps with room above. */
@Composable
public fun MintSection(
    text: String,
    modifier: Modifier = Modifier,
) {
    MonoLabel(text, modifier.padding(top = 22.dp, bottom = 4.dp).semantics { heading() })
}

/** Running words inside a sheet: an intro, a note, an error in [MintColors.Error]. */
@Composable
public fun MintBody(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MintColors.Body,
) {
    BasicText(
        text,
        modifier.padding(vertical = 2.dp),
        style = MintType.body(LocalMintFonts.current).copy(color = color, fontSize = 14.sp, lineHeight = 20.sp),
    )
}

/** A row that is not itself a button: [text], a [note] under it, and [trailing] at the end (a text action, a spinner). */
@Composable
public fun MintLineRow(
    text: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val fonts = LocalMintFonts.current
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(text, style = MintType.title(fonts).copy(color = MintColors.Bone))
            if (note != null) BasicText(note, style = MintType.label(fonts))
        }
        trailing()
    }
}

/** Work under way: a quarter arc in the accent turning over a hairline ring. */
@Composable
public fun MintSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
) {
    val accent = LocalMintAccent.current
    val turn by rememberInfiniteTransition().animateFloat(
        0f,
        360f,
        infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
    )
    Canvas(modifier.size(size)) {
        val stroke = 1.5.dp.toPx()
        drawCircle(MintColors.Line, style = Stroke(stroke))
        drawArc(accent, turn, 90f, false, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}
