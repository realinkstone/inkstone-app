package app.inkstone.ios.web

import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_after
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time
import kotlin.time.TimeSource

// Every UIKit and WebKit call of the web view support runs on the main queue. The engine calls from any thread, so each entry
// point hops here first, and all the state of a run is touched only here.

/** Runs [block] on the main queue, later, even when called from it. */
internal fun onMain(block: () -> Unit) {
    dispatch_async(dispatch_get_main_queue(), block)
}

/** A one shot timer on the main queue. Scheduling again replaces the last one; [cancel] drops it. Use from the main queue only. */
internal class MainTimer {
    private var generation = 0

    fun schedule(
        millis: Long,
        block: () -> Unit,
    ) {
        val mine = ++generation
        dispatch_after(dispatch_time(DISPATCH_TIME_NOW, millis * NANOS_PER_MILLI), dispatch_get_main_queue()) {
            if (mine == generation) block()
        }
    }

    fun cancel() {
        generation++
    }

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L
    }
}

/** Milliseconds since it was made, on a clock that never jumps. */
internal class Stopwatch {
    private val start = TimeSource.Monotonic.markNow()

    fun millis(): Long = start.elapsedNow().inWholeMilliseconds
}
