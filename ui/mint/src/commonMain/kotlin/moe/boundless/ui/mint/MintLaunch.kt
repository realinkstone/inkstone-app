package moe.boundless.ui.mint

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.floor
import kotlin.time.TimeSource

/**
 * Where the launch ledger puts its mark, so the native launch screens can draw the same first frame: the gold R [MARK_WIDTH] of the
 * window wide (at most [MARK_MAX]), [GUTTER] in from the leading edge, its centre [MARK_CENTER] of the way down.
 */
public object MintLaunchLayout {
    public const val MARK_WIDTH: Float = 0.28f
    public val MARK_MAX: Dp = 132.dp
    public val GUTTER: Dp = 24.dp
    public const val MARK_CENTER: Float = 0.2f
    public const val ROWS_TOP: Float = 0.36f

    // The R of brand-assets/mint/icons/reader-icon.svg and its box in that 1024 grid.
    internal const val B_LEFT = 222.23f
    internal const val B_TOP = 275.11f
    internal const val B_WIDTH = 579.54f
    internal const val B_HEIGHT = 472.41f
    internal const val B =
        "M222.23 747.52L222.23 275.11L631.48 275.11Q684.35 275.11 719.71 297.08Q755.07 319.05 772.93 354.76Q790.78 390." +
            "46 790.78 431.66Q790.78 479.04 769.84 515.78Q748.89 552.51 708.38 574.48L801.77 747.52L610.19 747.52L538.78 59" +
            "9.89L391.84 599.89L391.84 747.52ZM391.84 482.47L571.74 482.47Q590.96 482.47 604.01 470.46Q617.06 458.44 617.06" +
            " 437.16Q617.06 422.74 610.88 412.78Q604.7 402.82 594.74 397.67Q584.78 392.52 571.74 392.52L391.84 392.52Z"

    /** The metal of the app icons, top to foot, in gold. */
    internal val Metal: List<Pair<Float, Color>> = mintMetalStops(MintColors.Gold).toList()
}

private object LaunchTimes {
    const val ROW_MS = 120
    const val REVEAL_MS = 70
    const val MIN_MS = 600L
    const val CAP_MS = 2_500L
    const val EXIT_MS = 320
    const val FADE_MS = 180
}

/** The gold R, in the icons' metal, filling its box. */
@Composable
public fun MintLaunchMark(modifier: Modifier = Modifier) {
    val path = remember { PathParser().parsePathString(MintLaunchLayout.B).toPath() }
    Canvas(modifier) {
        val k = size.width / MintLaunchLayout.B_WIDTH
        val l = MintLaunchLayout
        val metal =
            Brush.linearGradient(
                *l.Metal.toTypedArray(),
                start = Offset(l.B_LEFT, l.B_TOP),
                end = Offset(l.B_LEFT + l.B_WIDTH * 0.35f, l.B_TOP + l.B_HEIGHT),
            )
        scale(k, k, Offset.Zero) {
            translate(-l.B_LEFT, -l.B_TOP) { drawPath(path, metal) }
        }
    }
}

/**
 * The launch screen: the gold R over a ledger of [rows] (the reader's tabs), each lit in turn by a run of the accent along its rule.
 * The last row waits on [ready]. With [animate] off the ledger stands still and the screen fades once [ready]. [onDone] runs when it has
 * faded out; the host then takes it away. [product] is the word at the foot opposite the pulsing name.
 */
@Composable
public fun MintLaunch(
    rows: List<String>,
    ready: Boolean,
    animate: Boolean,
    product: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    val accent = LocalMintAccent.current
    val sweep = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    val count by rememberUpdatedState(rows.size)
    val isReady by rememberUpdatedState(ready)
    val finish by rememberUpdatedState(onDone)
    val pulse by rememberInfiniteTransition().animateFloat(
        0.35f,
        1f,
        infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse),
    )

    LaunchedEffect(rows.size) {
        if (rows.isNotEmpty()) reveal.animateTo(rows.size.toFloat(), tween(rows.size * LaunchTimes.REVEAL_MS, easing = LinearEasing))
    }
    val moves by rememberUpdatedState(animate)
    LaunchedEffect(Unit) {
        val start = TimeSource.Monotonic.markNow()
        val capped = { start.elapsedNow().inWholeMilliseconds > LaunchTimes.CAP_MS }
        // A row at a time; the last one holds until the app is there.
        while (!capped()) {
            val n = count
            if (isReady && (!moves || sweep.value >= n)) break
            val target = if (isReady) n.toFloat() else (n - 1).coerceAtLeast(0).toFloat()
            if (moves && n > 0 && sweep.value < target) {
                val next = minOf(target, floor(sweep.value) + 1f)
                sweep.animateTo(next, tween(((next - sweep.value) * LaunchTimes.ROW_MS).toInt(), easing = LinearEasing))
            } else {
                withFrameNanos { }
            }
        }
        val rest = LaunchTimes.MIN_MS - start.elapsedNow().inWholeMilliseconds
        if (moves && rest > 0) delay(rest)
        exit.animateTo(1f, tween(if (moves) LaunchTimes.EXIT_MS else LaunchTimes.FADE_MS, easing = MintMotion.Ease))
        finish()
    }

    val mono = TextStyle(fontFamily = fonts.mono, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.12.em)
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 1f - exit.value }
            .background(MintColors.Page)
            .clearAndSetSemantics { },
    ) {
        val markWidth = min(maxWidth * MintLaunchLayout.MARK_WIDTH, MintLaunchLayout.MARK_MAX)
        val markHeight = markWidth * (MintLaunchLayout.B_HEIGHT / MintLaunchLayout.B_WIDTH)
        val lift = (-12).dp * exit.value
        MintLaunchMark(
            Modifier
                .offset(MintLaunchLayout.GUTTER, maxHeight * MintLaunchLayout.MARK_CENTER - markHeight / 2)
                .size(markWidth, markHeight),
        )
        Column(
            Modifier
                .padding(horizontal = MintLaunchLayout.GUTTER)
                .offset(y = maxHeight * MintLaunchLayout.ROWS_TOP + lift)
                .fillMaxWidth(),
        ) {
            rows.forEachIndexed { i, label ->
                val shown = (reveal.value - i).coerceIn(0f, 1f)
                val lit = if (animate) (sweep.value - i).coerceIn(0f, 1f) else 0f
                LedgerRow(i + 1, label, shown, lit, accent, mono)
            }
            if (rows.isNotEmpty()) {
                Spacer(
                    Modifier
                        .fillMaxWidth()
                        .height(MintMetrics.Hairline)
                        .graphicsLayer { alpha = reveal.value / rows.size }
                        .background(MintColors.Line),
                )
            }
        }
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = MintLaunchLayout.GUTTER)
                .padding(bottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding() + 28.dp),
        ) {
            BasicText("BOUNDLESS", style = mono.copy(color = MintColors.Gold.copy(alpha = if (animate) pulse else 1f)))
            Spacer(Modifier.weight(1f))
            BasicText(product.mintCaps(), style = mono.copy(color = MintColors.Dim))
        }
    }
}

// One line of the ledger: its rule, the number and the name. The accent runs along the rule as the row lights, with a bright head.
@Composable
private fun LedgerRow(
    number: Int,
    label: String,
    shown: Float,
    lit: Float,
    accent: Color,
    style: TextStyle,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .graphicsLayer {
                alpha = shown
                translationY = (1f - shown) * 6.dp.toPx()
            }.drawBehind {
                val rule = MintMetrics.Hairline.toPx()
                drawRect(MintColors.Line, size = size.copy(height = rule))
                if (lit > 0f) {
                    val x = size.width * lit
                    drawRect(accent, size = size.copy(width = x, height = rule))
                    if (lit < 1f) {
                        val r = 28.dp.toPx()
                        drawRect(
                            Brush.radialGradient(listOf(accent.copy(alpha = 0.55f), Color.Transparent), Offset(x, rule / 2), r),
                            topLeft = Offset(x - r, -r),
                            size =
                                androidx.compose.ui.geometry
                                    .Size(r * 2, r * 2),
                        )
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(number.toString().padStart(2, '0'), style = style.copy(color = lerp(MintColors.Dim, accent, lit)))
            Spacer(Modifier.width(14.dp))
            BasicText(label.mintCaps(), style = style.copy(color = lerp(MintColors.Dim, MintColors.Bone, lit)))
        }
        if (lit >= 1f) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .size(5.dp)
                    .background(accent),
            )
        }
    }
}
