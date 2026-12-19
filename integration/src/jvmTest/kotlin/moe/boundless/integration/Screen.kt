package moe.boundless.integration

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.data.testing.perfBudgetScale
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The longest a flow test waits for a screen to reach a state. The first call into a source loads a script engine. */
private val AWAIT_STATE = 20.seconds * perfBudgetScale

/**
 * One open screen: its state holder and the store that ends its life, as a view holds them. [send] is the view's
 * `onEvent`, and [await] waits in real time because the work runs on real threads.
 */
internal class Screen<S : Any, E : Any>(
    val viewModel: ScreenViewModel<S, E>,
    private val store: ViewModelStore,
) {
    /** The state now. */
    val state: S get() = viewModel.state.value

    /** Sends [event] as the view would. */
    fun send(event: E) = viewModel.onEvent(event)

    /** Waits until the state satisfies [until] and returns it. Fails with the last state when it never does. */
    suspend fun await(
        what: String,
        timeout: Duration = AWAIT_STATE,
        until: (S) -> Boolean,
    ): S = withTimeoutOrNull(timeout) { viewModel.state.first(until) } ?: fail("Waited $timeout for $what. The state was $state")

    /** Leaves the screen: ends the state holder's life as `ScreenHolder.close` does. */
    fun leave() = store.clear()
}
