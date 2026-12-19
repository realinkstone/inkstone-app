package moe.boundless.desktop.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.theme.panel

/** The numbers of the way a page's groups arrive. Pure, so a test pins them. */
internal object Appear {
    /** How far a group rises as it arrives, in dp. */
    const val RISE_DP = 14f

    /** How long a group takes to settle. */
    const val SETTLE_MILLIS = 300

    /** The wait between one group and the next, so a page arrives in a short cascade and not as a block. */
    const val BEAT_MILLIS = 40L

    /** No group waits for more than this many beats. */
    const val MAX_BEATS = 6

    // A fast start that settles gently, the same curve the kit's rows rise on.
    val Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    /** The wait before the group at [index] starts. */
    fun delayFor(index: Int): Long = index.coerceIn(0, MAX_BEATS) * BEAT_MILLIS

    /** Where the group is at fraction [progress]: how opaque it is, and how far under its place in dp. */
    fun alphaAt(progress: Float): Float = progress.coerceIn(0f, 1f)

    fun offsetDp(progress: Float): Float = (1f - progress.coerceIn(0f, 1f)) * RISE_DP

    private val seen = HashSet<String>()

    /** Whether [key] has not arrived yet in this run of the app, and marks it as arrived. */
    fun firstTime(key: String): Boolean = seen.add(key)

    /** Forgets every arrival, for a test. */
    fun reset() = seen.clear()
}

/**
 * The first time a group shows in this run of the app it rises into place a beat after the one before it, so a hub arrives like a
 * title sequence. It plays once (a tab switched back to does not replay it), holds still under Reduce Visual Effects, and only moves
 * through the layer, so it costs no layout.
 */
@Composable
internal fun Modifier.appearOnce(
    key: String,
    index: Int,
): Modifier {
    val reduced = rememberReduceMotion()
    val play = remember(key, reduced) { !reduced && Appear.firstTime(key) }
    val progress = remember(key, reduced) { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(key, play) {
        if (!play) return@LaunchedEffect
        delay(Appear.delayFor(index))
        progress.animateTo(1f, tween(Appear.SETTLE_MILLIS, easing = Appear.Easing))
    }
    return graphicsLayer {
        val p = progress.value
        if (p < 1f) {
            alpha = Appear.alphaAt(p)
            translationY = Appear.offsetDp(p) * density
        }
    }
}
