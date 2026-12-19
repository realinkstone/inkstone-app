package moe.boundless.core.common

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate

/** A segment of the Community home. */
public enum class CommunityHandoffSegment {
    Boards,
    Friends,
    Guilds,
}

/**
 * A Community segment a link wants open, such as Friends for `boundless://friends`. The shell leaves it and the Community home
 * holder takes it once, whether that holder exists yet or not. One instance for the app.
 */
public class CommunityHandoff {
    private val waiting = MutableStateFlow<CommunityHandoffSegment?>(null)

    /** The segment waiting to be opened, or null. */
    public val pending: StateFlow<CommunityHandoffSegment?> get() = waiting

    /** Leaves [segment] for the Community home. */
    public fun request(segment: CommunityHandoffSegment) {
        waiting.value = segment
    }

    /** Takes the waiting segment and clears it, or returns null when there is none. */
    public fun take(): CommunityHandoffSegment? = waiting.getAndUpdate { null }
}
