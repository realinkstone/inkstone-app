package moe.boundless.core.common

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update

/** Whether the app is in front, set by the platform. True until a platform says otherwise, so a graph that never wires it works as before. */
public class AppForeground {
    private val state = MutableStateFlow(true)
    private val open = MutableStateFlow(0)

    public val isForeground: StateFlow<Boolean> get() = state

    /** True while the app is in front and nobody is reading or watching: the time for work on the sources that can wait. */
    public val isSpare: Flow<Boolean> = combine(state, open) { front, count -> front && count == 0 }.distinctUntilChanged()

    public fun set(inFront: Boolean) {
        state.value = inFront
    }

    /** A reader or a player opened. Each call is ended by one [released]. */
    public fun absorbed() {
        open.update { it + 1 }
    }

    /** The reader or player of one [absorbed] closed. */
    public fun released() {
        open.update { (it - 1).coerceAtLeast(0) }
    }
}
