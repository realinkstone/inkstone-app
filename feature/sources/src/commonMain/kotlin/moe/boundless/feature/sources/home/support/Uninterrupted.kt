package moe.boundless.feature.sources.home.support

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Runs [work] to its end even when the screen goes away, then hands its result to [publish] only while the screen is still
 * there (design section 4). An install, an update and a remove are several steps, and a cancellation between two of them
 * leaves a half done source, so leaving the screen finishes the call and drops only the message.
 *
 * Both lambdas run on the scope's dispatcher, the main one, so [publish] may touch the state holder's fields.
 */
internal fun <T> CoroutineScope.launchUninterrupted(
    work: suspend () -> T,
    publish: (T) -> Unit,
): Job =
    launch {
        val result = withContext(NonCancellable) { work() }
        if (isActive) publish(result)
    }
