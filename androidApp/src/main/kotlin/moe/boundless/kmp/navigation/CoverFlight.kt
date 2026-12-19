package moe.boundless.kmp.navigation

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.util.lerp
import moe.boundless.kmp.ui.theme.panel

/*
 * The cover that flies: the series page grows out of the cover that was tapped, as the Flutter cover hero does and the Apple zoom does. A
 * title can show up on one screen several times (a shelf and a grid), so covers are not matched by a shared key. Each cover tells the
 * registry where it is, the shell notes where the last tap landed, and the series page asks for the cover under that tap.
 */

private const val RECENT_TAP_MS = 1500L
private const val FLIGHT_MS = 420
private const val SMALLEST = 1f

/** Where each cover on screen is, so the page that opens can find the one that was tapped. */
internal class CoverFlights {
    private class Source(
        val key: String,
        val coordinates: LayoutCoordinates,
    )

    private val sources = HashMap<Any, Source>()
    private var tapAt: Offset? = null
    private var tapTime = 0L

    fun noteTap(inWindow: Offset) {
        tapAt = inWindow
        tapTime = SystemClock.uptimeMillis()
    }

    fun update(
        token: Any,
        key: String,
        coordinates: LayoutCoordinates,
    ) {
        sources[token] = Source(key, coordinates)
    }

    fun remove(token: Any) {
        sources.remove(token)
    }

    /** The bounds in the window of the cover of [key] that the last tap landed on, or null when no cover was tapped to open it. */
    fun origin(key: String): Rect? {
        val tap = tapAt ?: return null
        if (SystemClock.uptimeMillis() - tapTime > RECENT_TAP_MS) return null
        return sources.values
            .firstOrNull { it.key == key && it.coordinates.isAttached && it.coordinates.boundsInWindow().contains(tap) }
            ?.coordinates
            ?.boundsInWindow()
    }
}

/** The registry the shell provides, or null where there is none (a preview, a test). */
internal val LocalCoverFlights = staticCompositionLocalOf<CoverFlights?> { null }

/** The key a title's covers share: the source and the title. */
internal fun coverFlightKey(
    sourceId: String,
    mangaId: String,
): String = "$sourceId:$mangaId"

/** The key of the series page being drawn, so its cover can fly from the cover that opened it. Null outside a series page. */
internal val LocalSeriesFlightKey = compositionLocalOf<String?> { null }

/** Marks a cover as a place the series page can grow from. A null [key] marks nothing. */
@Composable
internal fun Modifier.coverFlightSource(key: String?): Modifier {
    val flights = LocalCoverFlights.current
    if (key == null || flights == null) return this
    val token = remember { Any() }
    DisposableEffect(token) { onDispose { flights.remove(token) } }
    return onGloballyPositioned { flights.update(token, key, it) }
}

/**
 * Makes the cover of the series page grow out of the cover that opened it: it starts where that cover was, at its size, and settles
 * in 420 ms. Nothing happens when the page was not opened from a cover, when Cover Fly Animation is off, or under Reduce Motion.
 */
@Composable
internal fun Modifier.coverFlightTarget(key: String?): Modifier {
    val flights = LocalCoverFlights.current
    if (key == null || flights == null) return this
    val enabled = MaterialTheme.panel.look.coverFly && !rememberReduceMotion()
    val origin = remember(key) { if (enabled) flights.origin(key) else null }
    var destination by remember { mutableStateOf<Rect?>(null) }
    val progress = remember { Animatable(if (origin == null) SMALLEST else 0f) }
    LaunchedEffect(destination) {
        if (origin != null && destination != null && progress.value < SMALLEST) {
            progress.animateTo(SMALLEST, tween(FLIGHT_MS, easing = FastOutSlowInEasing))
        }
    }
    return onGloballyPositioned { if (destination == null) destination = it.boundsInWindow() }
        .graphicsLayer {
            val to = destination
            if (origin != null && progress.value < SMALLEST) {
                // Until the page has been laid out the cover waits unseen, so it never shows at its resting place for a frame.
                if (to == null) {
                    alpha = 0f
                } else {
                    val p = progress.value
                    scaleX = lerp(origin.width / to.width, SMALLEST, p)
                    scaleY = lerp(origin.height / to.height, SMALLEST, p)
                    translationX = lerp(origin.center.x - to.center.x, 0f, p)
                    translationY = lerp(origin.center.y - to.center.y, 0f, p)
                }
            }
        }
}
