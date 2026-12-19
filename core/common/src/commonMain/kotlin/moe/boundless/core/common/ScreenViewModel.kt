package moe.boundless.core.common

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.StateFlow

/**
 * The shape every screen state holder has: one immutable [state] published as a flow and one [onEvent] entry point
 * (ADR 0004). Compose collects [state] with the lifecycle; the Apple umbrella wraps a screen holder around any
 * subclass, so Swift needs one generic adapter instead of a bridge per screen.
 *
 * [S] and [E] are plain classes and interfaces only: no value classes, no function types and no generics of their own
 * at the top level, because the framework export turns each of them into an Objective-C type.
 */
public abstract class ScreenViewModel<S : Any, E : Any> : ViewModel() {
    /** Everything the screen shows. A new value is published for every change, never mutated in place. */
    public abstract val state: StateFlow<S>

    /** The only way the view tells the state holder anything. Returns at once; work runs on the view model's scope. */
    public abstract fun onEvent(event: E)
}
