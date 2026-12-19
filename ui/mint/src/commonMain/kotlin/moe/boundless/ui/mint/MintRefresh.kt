package moe.boundless.ui.mint

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The numbers of the pull. */
internal object PullRules {
    /** How far the finger must travel past the top, in dp, before letting go refreshes. */
    const val THRESHOLD_DP = 80f

    /** How much of the finger's travel the pull follows: the further it goes the heavier it feels. */
    const val RESISTANCE = 0.5f

    /** The most the content is moved down, in dp. */
    const val REVEAL_DP = 36f

    /** Whether the pull at [pull] (in pixels) is far enough to refresh on release. */
    fun armed(
        pull: Float,
        thresholdPx: Float,
    ): Boolean = pull >= thresholdPx

    /** The share of the way to the threshold, 0 to 1. */
    fun share(
        pull: Float,
        thresholdPx: Float,
    ): Float = if (thresholdPx <= 0f) 0f else (pull / thresholdPx).coerceIn(0f, 1f)
}

/**
 * Pull down from the top to refresh, in the Mint look: the content follows the pull a little, an accent rule grows along the top as the
 * pull nears the threshold, and a sliding rule runs while [refreshing]. Letting go past the threshold sends [onRefresh] once. It reads
 * the touch drag only, so a mouse wheel never starts it; [enabled] turns it off for a platform with no touch (the desktop has its own
 * Refresh command).
 */
@Composable
public fun PullToRefresh(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    enabled: Boolean,
    animate: Boolean,
    pullWords: String,
    releaseWords: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        Box(modifier.fillMaxSize()) {
            content()
            if (refreshing) SweepStrip(animate, Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
        return
    }
    val density = LocalDensity.current
    val thresholdPx = with(density) { PullRules.THRESHOLD_DP.dp.toPx() }
    val revealPx = with(density) { PullRules.REVEAL_DP.dp.toPx() }
    val currentRefreshing by rememberUpdatedState(refreshing)
    val currentRefresh by rememberUpdatedState(onRefresh)
    val scope = rememberCoroutineScope()
    val rest = remember { Animatable(0f) }
    var pull by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(refreshing) {
        if (refreshing) pull = 0f
    }
    val connection =
        remember(thresholdPx) {
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source != NestedScrollSource.UserInput || pull <= 0f || available.y >= 0f) return Offset.Zero
                    // Pushing back up takes the pull in first, so the list does not move under a pulled header.
                    val taken = available.y.coerceAtLeast(-pull)
                    pull += taken
                    return Offset(0f, taken)
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source != NestedScrollSource.UserInput || available.y <= 0f || currentRefreshing) return Offset.Zero
                    pull += available.y * PullRules.RESISTANCE
                    return Offset(0f, available.y)
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    val held = pull
                    if (held <= 0f) return Velocity.Zero
                    if (PullRules.armed(held, thresholdPx) && !currentRefreshing) currentRefresh()
                    rest.snapTo(held)
                    pull = 0f
                    scope.launch { rest.animateTo(0f, tween(if (animate) SETTLE_MS else 0, easing = MintMotion.Ease)) }
                    return Velocity(0f, available.y.coerceAtLeast(0f))
                }
            }
        }
    val shown = if (pull > 0f) pull else rest.value
    val shift = (PullRules.share(shown, thresholdPx) * revealPx).coerceAtMost(revealPx)
    Box(modifier.fillMaxSize().nestedScroll(connection)) {
        if (shown > 0f && !refreshing) {
            MonoLabel(
                if (PullRules.armed(shown, thresholdPx)) releaseWords else pullWords,
                Modifier.align(Alignment.TopCenter).graphicsLayer { alpha = PullRules.share(shown, thresholdPx) },
            )
        }
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = shift }) { content() }
        when {
            refreshing -> SweepStrip(animate, Modifier.fillMaxWidth().align(Alignment.TopCenter))
            shown > 0f -> MintProgressBar(PullRules.share(shown, thresholdPx), Modifier.align(Alignment.TopCenter), height = 2.dp)
        }
    }
}

private const val SETTLE_MS = 260

private const val SWEEP_MS = 1300
private const val SWEEP_SHARE = 0.3f
private val StripHeight = 2.dp

/** A hairline with a segment of the accent that slides along it, again and again. At rest (no [animate]) the segment sits at the start. */
@Composable
public fun SweepStrip(
    animate: Boolean,
    modifier: Modifier,
) {
    val accent = LocalMintAccent.current
    val progress =
        if (animate) {
            rememberInfiniteTransition()
                .animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(SWEEP_MS, easing = MintMotion.Ease), RepeatMode.Restart),
                ).value
        } else {
            0f
        }
    Box(
        modifier
            .height(StripHeight)
            .background(MintColors.Line)
            .drawBehind {
                val segment = size.width * SWEEP_SHARE
                val from = ((size.width + segment) * progress - segment).coerceAtLeast(0f)
                val to = ((size.width + segment) * progress).coerceAtMost(size.width)
                if (to > from) {
                    drawRect(accent, Offset(from.roundToInt().toFloat(), 0f), Size((to - from).roundToInt().toFloat(), size.height))
                }
            },
    )
}
