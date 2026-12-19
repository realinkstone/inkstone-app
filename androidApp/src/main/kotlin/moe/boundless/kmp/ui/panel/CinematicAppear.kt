package moe.boundless.kmp.ui.panel

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import moe.boundless.kmp.navigation.rememberReduceMotion

private const val RISE_DP = 22f
private const val FROM_SCALE = 0.97f
private const val SETTLE_MS = 520
private const val BEAT_MS = 45L
private const val BEATS = 7

// A fast start that settles gently, like the whoosh of the reader.
private val RiseEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/**
 * The rows already shown in one list, so scrolling back up does not play their entrance again. Remember one for each list and hand it to
 * every row of it.
 */
internal class SeenRows(
    private val limit: Int = Int.MAX_VALUE,
) {
    private val keys = HashSet<Any>()

    fun contains(key: Any): Boolean = key in keys

    fun add(key: Any) {
        if (keys.size >= limit) keys.clear()
        keys += key
    }
}

/** The rows of the list being drawn that have already played their entrance, provided by the list. */
internal val LocalSeenRows = androidx.compose.runtime.compositionLocalOf { GlobalSeenRows }

/** The rows of every list that has not given its own, so a tab switched back to does not play its rows in again. It forgets when it grows large. */
internal val GlobalSeenRows = SeenRows(limit = GLOBAL_LIMIT)

private const val GLOBAL_LIMIT = 4000

/**
 * Where a row first shows: it rises and settles a beat after the one before it, so a list arrives like a title sequence and not as a
 * block. A row plays it once, holds still under Reduce Motion, and never waits for more than a few beats.
 */
@Composable
internal fun Modifier.cinematicAppear(
    key: Any,
    index: Int,
): Modifier {
    val seen = LocalSeenRows.current
    val reduce = rememberReduceMotion()
    val play = remember(key) { !reduce && !seen.contains(key) }
    val progress = remember(key) { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(key) {
        seen.add(key)
        if (play) {
            delay((index % BEATS) * BEAT_MS)
            progress.animateTo(1f, tween(SETTLE_MS, easing = RiseEasing))
        }
    }
    return graphicsLayer {
        val p = progress.value
        if (p < 1f) {
            alpha = p
            translationY = (1f - p) * RISE_DP * density
            val scale = FROM_SCALE + (1f - FROM_SCALE) * p
            scaleX = scale
            scaleY = scale
        }
    }
}
