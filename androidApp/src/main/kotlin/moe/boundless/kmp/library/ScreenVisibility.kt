package moe.boundless.kmp.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.LifecycleStartEffect
import moe.boundless.feature.library.LibraryEvent

/**
 * Turns the lifecycle into the two visibility events of the Library holder (design section 4): one `ScreenStarted` when the screen
 * becomes visible and one `ScreenStopped` when it stops, however often the framework repeats itself. The holder starts from its
 * creation, so the first start is a no op there.
 */
internal class ScreenVisibility(
    private val send: (LibraryEvent) -> Unit,
) {
    private var started = false

    /** The screen became visible. */
    fun start() {
        if (started) return
        started = true
        send(LibraryEvent.ScreenStarted)
    }

    /** The screen stopped, or left the composition. */
    fun stop() {
        if (!started) return
        started = false
        send(LibraryEvent.ScreenStopped)
    }
}

/** Sends `ScreenStarted` and `ScreenStopped` for the screen it is composed in. A tab that leaves the composition stops. */
@Composable
internal fun LibraryVisibilityEffect(onEvent: (LibraryEvent) -> Unit) {
    val current by rememberUpdatedState(onEvent)
    val visibility = remember { ScreenVisibility { current(it) } }
    LifecycleStartEffect(visibility) {
        visibility.start()
        onStopOrDispose { visibility.stop() }
    }
}
