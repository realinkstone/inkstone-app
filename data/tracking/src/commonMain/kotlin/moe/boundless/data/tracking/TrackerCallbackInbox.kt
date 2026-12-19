package moe.boundless.data.tracking

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.receiveAsFlow
import moe.boundless.core.model.tracking.TrackerId

/** How one browser sign in ended, for the Tracking page to say. [error] is a sentence, or null for success. */
public data class TrackerSignInOutcome(
    val tracker: TrackerId,
    val error: String?,
)

/**
 * Where the return of a tracker's browser sign in (`boundless://auth/<tracker>`) waits for whoever completes it, and where the
 * outcome is told. The shell offers a callback and has nothing more to do with it, so a sign in that relaunched the app is still
 * completed once the processor starts. One instance for the app.
 */
public class TrackerCallbackInbox {
    private val incoming = Channel<TrackerCallback>(capacity = CAPACITY, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val finished =
        MutableSharedFlow<TrackerSignInOutcome>(
            replay = 1,
            extraBufferCapacity = CAPACITY,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )

    /** The callbacks offered, each delivered once, to a single collector. */
    public val callbacks: Flow<TrackerCallback> = incoming.receiveAsFlow()

    /**
     * How each sign in ended. The last outcome is kept until [consumed], so a page that opens after the callback relaunched the app
     * still hears it.
     */
    public val outcomes: SharedFlow<TrackerSignInOutcome> = finished.asSharedFlow()

    public fun offer(callback: TrackerCallback) {
        incoming.trySend(callback)
    }

    /** Tells how a sign in ended. */
    public fun report(outcome: TrackerSignInOutcome) {
        finished.tryEmit(outcome)
    }

    /** Drops [outcome] from what a late listener would hear, once a page has told it. A newer outcome stays. */
    @OptIn(ExperimentalCoroutinesApi::class)
    public fun consumed(outcome: TrackerSignInOutcome) {
        if (finished.replayCache.lastOrNull() == outcome) finished.resetReplayCache()
    }

    private companion object {
        const val CAPACITY = 4
    }
}
