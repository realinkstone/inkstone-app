package moe.boundless.core.common

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Whether the app is in front, set by the platform. True until a platform says otherwise, so a graph that never wires it works as before. */
public class AppForeground {
    private val state = MutableStateFlow(true)

    public val isForeground: StateFlow<Boolean> get() = state

    public fun set(inFront: Boolean) {
        state.value = inFront
    }
}
