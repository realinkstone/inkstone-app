package moe.boundless.kmp.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.tag

private val HintWidth = 4.dp
private val HintHeight = 44.dp
private val HintGap = 4.dp
private const val HINT_RESTING_ALPHA = 0.55f

/** The system gesture inset at the leading edge, in dp. The strip reaches past it so it does not sit under the back gesture. */
@Composable
private fun leadingGestureInsetDp(): Float {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val insets = WindowInsets.systemGestures
    val px = if (direction == LayoutDirection.Rtl) insets.getRight(density, direction) else insets.getLeft(density, direction)
    return px / density.density
}

/**
 * Summons the sidebar by an inward drag from the strip at the leading edge ([summonStripWidth] wide). The drag is read before the
 * page and consumed only once it counts, so a tap, a vertical scroll or a swipe from elsewhere stays the page's. The drawer opens
 * with its own motion and not under the finger, which the Material drawer cannot do from outside.
 */
@Composable
internal fun Modifier.summonFromEdge(
    enabled: Boolean,
    onSummon: () -> Unit,
): Modifier {
    if (!enabled) return this
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val stripPx = summonStripWidth(leadingGestureInsetDp()) * density.density
    val currentSummon by rememberUpdatedState(onSummon)
    return pointerInput(stripPx, rtl) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!startsInSummonStrip(down.position.x, size.width.toFloat(), stripPx, rtl)) return@awaitEachGesture
            val swipe = EdgeSwipe(rtl = rtl, slopPx = viewConfiguration.touchSlop)
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                if (change == null || !change.pressed) return@awaitEachGesture
                val moved = change.positionChange()
                if (swipe.move(moved.x, moved.y)) {
                    change.consume()
                    currentSummon()
                    return@awaitEachGesture
                }
            }
        }
    }
}

/**
 * Summons the sidebar by a press and hold on this bar item, and as the screen reader action "Show sidebar". A hold swallows the
 * rest of the press, so the lift does not select the tab.
 */
@Composable
internal fun Modifier.summonOnHold(onSummon: (() -> Unit)?): Modifier {
    if (onSummon == null) return this
    val label = stringResource(R.string.nav_show_sidebar)
    val currentSummon by rememberUpdatedState(onSummon)
    return semantics {
        customActions =
            listOf(
                CustomAccessibilityAction(label) {
                    currentSummon()
                    true
                },
            )
    }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val held =
                withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    waitForLiftOrStray(down, viewConfiguration.touchSlop)
                } == null
            if (held) {
                currentSummon()
                swallowRestOfPress(down.id)
            }
        }
    }
}

// Returns when the finger lifts or wanders off the item, which is a tap or a drag and not a hold.
private suspend fun AwaitPointerEventScope.waitForLiftOrStray(
    down: PointerInputChange,
    slopPx: Float,
) {
    while (true) {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return
        if (!change.pressed || (change.position - down.position).getDistance() > slopPx) return
    }
}

// Consumes the pointer until it lifts, before the item below reads the lift as a tap.
private suspend fun AwaitPointerEventScope.swallowRestOfPress(id: PointerId) {
    while (true) {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == id } ?: return
        change.consume()
        if (!change.pressed) return
    }
}

/**
 * The grabber that flashes at the leading edge (the Flutter edge hint). It plays once each time [trigger] passes [playedTrigger]
 * and records it with [onPlayed].
 */
@Composable
internal fun BoxScope.SummonHint(
    trigger: Int,
    playedTrigger: Int,
    onPlayed: (Int) -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val currentPlayed by rememberUpdatedState(onPlayed)
    LaunchedEffect(trigger) {
        if (trigger > playedTrigger) {
            currentPlayed(trigger)
            progress.snapTo(0f)
            progress.animateTo(1f, tween(HINT_MILLIS, easing = LinearEasing))
            progress.snapTo(0f)
        }
    }
    val running by remember { derivedStateOf { progress.value > 0f } }
    if (!running) return
    val inset = leadingGestureInsetDp()
    Box(
        modifier =
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = (inset + HintGap.value).dp)
                .size(width = HintWidth, height = HintHeight)
                .tag(NavigationTags.SIDEBAR_HINT)
                .graphicsLayer { alpha = hintAlpha(progress.value) * HINT_RESTING_ALPHA }
                .background(MaterialTheme.colorScheme.onSurfaceVariant, RoundedCornerShape(HintWidth / 2)),
    )
}
