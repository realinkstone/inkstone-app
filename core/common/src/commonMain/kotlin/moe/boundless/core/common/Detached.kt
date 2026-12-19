package moe.boundless.core.common

import kotlinx.coroutines.CancellationException

/**
 * Runs [block] for work nobody waits on, such as the update check a few seconds after launch. A failure goes to [onFailure]
 * and stops there, because an exception nobody catches in a detached coroutine ends the process, on Android and on
 * Kotlin/Native alike. An Error (out of memory, a failed assertion) is reported the same way, wrapped with its type: on 2026-12-09
 * one escaped the automatic backup on an iPhone and ended the app. Cancellation is the one thing that is not swallowed.
 */
public suspend fun runDetached(
    onFailure: (Exception) -> Unit,
    block: suspend () -> Unit,
) {
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (
        @Suppress("TooGenericExceptionCaught") failure: Exception,
    ) {
        onFailure(failure)
    } catch (
        @Suppress("TooGenericExceptionCaught") fault: Error,
    ) {
        onFailure(IllegalStateException("${fault::class.simpleName}: ${fault.message}", fault))
    }
}
