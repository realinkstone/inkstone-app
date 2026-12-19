package moe.boundless.ui.mint

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * The places of a page that have made their entrance. A lazy list drops what scrolls away and builds it again when it comes back, so
 * the page keeps one of these and an item that returns is shown at once instead of rising a second time.
 */
public class Entrances {
    private val played = HashSet<Any>()
    private var settled = false

    /** True the first time [key] asks, false every time after: only the first asker plays its entrance. */
    internal fun claim(key: Any): Boolean = !settled && played.add(key)

    /** From now on nothing plays: what is built next is simply there, as after a switch within the page. */
    public fun settle() {
        settled = true
    }
}

/** Keeps the [Entrances] of a page for as long as the page is on screen. */
@Composable
public fun rememberEntrances(): Entrances = remember { Entrances() }

/** The numbers of an entrance. Pure, so a test pins them. */
internal object EntranceRules {
    /** The wait between one item's entrance and the next one's, in ms. */
    const val STAGGER_MS = 60

    /** After this many steps the wait stops growing, so a long list never makes the last item wait for the first screenful. */
    const val MAX_STEPS = 6

    /** How long the item at [index] waits before it rises: nothing for the first, one step more for each after it, up to the cap. */
    fun delayMs(index: Int): Int = index.coerceIn(0, MAX_STEPS) * STAGGER_MS
}

/**
 * Whether the thing under [key] plays its entrance now: the first time it is built in [entrances], and only with [animate] on. A thing
 * that animates by itself, such as a headline, takes its own switch from this, so it does not play again when a list builds it anew.
 */
@Composable
public fun rememberPlays(
    entrances: Entrances,
    key: Any,
    animate: Boolean = true,
): Boolean = remember(key) { animate && entrances.claim(key) }

/**
 * How far a thing that draws itself in has come, from 0 to 1. The first time [key] is built in [entrances] it waits the stagger of
 * its [index], then runs over [durationMs] on the Mint ease; with [animate] off (tests, reduced motion) or a [key] that has played
 * already it is complete at once. The value is a state, to be read where the thing draws, so the frames cost no recomposition.
 */
@Composable
public fun rememberDrawIn(
    entrances: Entrances,
    key: Any,
    index: Int = 0,
    animate: Boolean = true,
    durationMs: Int = MintMotion.LETTER_MS,
): State<Float> {
    val plays = rememberPlays(entrances, key, animate)
    val progress = remember(key) { Animatable(if (plays) 0f else 1f) }
    LaunchedEffect(key) {
        if (plays) {
            delay(EntranceRules.delayMs(index).toLong())
            progress.animateTo(1f, tween(durationMs, easing = MintMotion.Ease))
        }
    }
    return progress.asState()
}

/**
 * Fades what it is on in while it rises [rise] from below, the way the Mint pages bring their rows in: the first time [key] is built
 * in [entrances], waiting a short stagger for each place [index] it stands after the first. With [animate] off (tests, reduced motion)
 * or a [key] that has played already it is simply there.
 */
@Composable
public fun Modifier.fadeUp(
    entrances: Entrances,
    key: Any,
    index: Int = 0,
    animate: Boolean = true,
    rise: Dp = 18.dp,
): Modifier {
    val progress = rememberDrawIn(entrances, key, index, animate, MintMotion.FADE_UP_MS)
    val risePx = with(LocalDensity.current) { rise.toPx() }
    return graphicsLayer {
        val shown = progress.value
        alpha = shown
        translationY = (1f - shown) * risePx
    }
}
