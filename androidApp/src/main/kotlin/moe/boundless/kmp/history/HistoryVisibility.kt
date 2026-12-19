package moe.boundless.kmp.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.LifecycleStartEffect
import moe.boundless.feature.history.HistoryEvent

/**
 * Turns the lifecycle into the two visibility events of the History holder (design section 4): one `ScreenStarted` when the
 * screen becomes visible and one `ScreenStopped` when it stops, however often the framework repeats itself. The holder starts from
 * its creation, so the first start is a no op there.
 */
internal class HistoryVisibility(
    private val send: (HistoryEvent) -> Unit,
) {
    private var started = false

    /** The screen became visible. */
    fun start() {
        if (started) return
        started = true
        send(HistoryEvent.ScreenStarted)
    }

    /** The screen stopped, or left the composition. */
    fun stop() {
        if (!started) return
        started = false
        send(HistoryEvent.ScreenStopped)
    }
}

/** Sends `ScreenStarted` and `ScreenStopped` for the screen it is composed in. A tab that leaves the composition stops. */
@Composable
internal fun HistoryVisibilityEffect(onEvent: (HistoryEvent) -> Unit) {
    val current by rememberUpdatedState(onEvent)
    val visibility = remember { HistoryVisibility { current(it) } }
    LifecycleStartEffect(visibility) {
        visibility.start()
        onStopOrDispose { visibility.stop() }
    }
}
