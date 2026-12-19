package moe.boundless.kmp.reader.wiring

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import moe.boundless.feature.reader.ReaderEvent

/**
 * Tells the holder when the reader is the screen in use: `ScreenStarted` on resume and `ScreenStopped` on pause. Resume and pause,
 * not start and stop, because a settings page or another reader pushed over this entry leaves it started, and the reading clock
 * would keep running with the position unwritten. [release] sends the stop for a route that leaves while it is still resumed.
 */
internal class ReaderLifecycleBridge(
    private val send: (ReaderEvent) -> Unit,
) : LifecycleEventObserver {
    private var running = false

    override fun onStateChanged(
        source: LifecycleOwner,
        event: Lifecycle.Event,
    ) {
        when (event) {
            Lifecycle.Event.ON_RESUME -> start()
            Lifecycle.Event.ON_PAUSE -> stop()
            else -> Unit
        }
    }

    /** Sends the stop if the reader is still running; a second call does nothing. */
    fun release() = stop()

    private fun start() {
        if (running) return
        running = true
        send(ReaderEvent.ScreenStarted)
    }

    private fun stop() {
        if (!running) return
        running = false
        send(ReaderEvent.ScreenStopped)
    }
}
