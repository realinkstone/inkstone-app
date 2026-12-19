package moe.boundless.data.sources.state

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import moe.boundless.core.common.DispatcherProvider

/** Runs everything where it is called, so a store test needs no scheduler and never waits for a thread. */
internal object ImmediateDispatchers : DispatcherProvider {
    override val io: CoroutineDispatcher = Dispatchers.Unconfined
    override val default: CoroutineDispatcher = Dispatchers.Unconfined
    override val main: CoroutineDispatcher = Dispatchers.Unconfined
}
