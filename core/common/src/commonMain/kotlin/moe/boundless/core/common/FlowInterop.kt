package moe.boundless.core.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Something a platform UI can stop, such as a [StateWatcher] subscription. */
public fun interface Cancellable {
    public fun cancel()
}

/**
 * Lets Swift observe a [StateFlow] without knowing about coroutines: read [current], and [watch] for every new
 * value on the main thread until the returned [Cancellable] is cancelled.
 */
public class StateWatcher<T : Any>(
    private val flow: StateFlow<T>,
) {
    public val current: T get() = flow.value

    public fun watch(onEach: (T) -> Unit): Cancellable {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val job: Job = scope.launch { flow.collect { onEach(it) } }
        return Cancellable { job.cancel() }
    }
}
