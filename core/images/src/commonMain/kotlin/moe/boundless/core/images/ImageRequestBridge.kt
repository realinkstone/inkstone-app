package moe.boundless.core.images

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Cancellable
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome

/** Receives a resolved request, once, on a background thread. */
public fun interface ImageRequestCallback {
    /** Called once with the request to send. */
    public fun onResolved(request: ImageRequest)
}

/** Receives the end of a descramble, once, on a background thread. Exactly one of [bytes] and [errorMessage] is set. */
public fun interface DescrambleCallback {
    /** Called once: [bytes] on success, [errorMessage] on failure. */
    public fun onResult(
        bytes: ByteArray?,
        errorMessage: String?,
    )
}

/**
 * The two image contracts as callbacks, so Swift calls them without coroutines (ADR 0004). Android's loader uses the
 * suspending contracts directly and never needs this. Work runs on the default dispatcher, never on the main thread, and
 * cancelling the returned handle means nobody waits any more: the callback is not called.
 */
public class ImageRequestBridge internal constructor(
    private val resolver: ImageRequestResolver,
    private val descrambler: ImageDescrambleGateway,
    dispatchers: DispatcherProvider,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)

    /** Resolves [ref] on the default dispatcher and calls [callback] once, unless the returned handle is cancelled first. */
    public fun resolve(
        ref: ImageRef,
        callback: ImageRequestCallback,
    ): Cancellable {
        val job = scope.launch { callback.onResolved(resolveGuarded(ref)) }
        return Cancellable { job.cancel() }
    }

    /** Puts a scrambled picture's [bytes] back in order and calls [callback] once, unless the returned handle is cancelled first. */
    public fun descramble(
        bytes: ByteArray,
        headers: Map<String, String>,
        recipe: String?,
        callback: DescrambleCallback,
    ): Cancellable {
        val job =
            scope.launch {
                when (val outcome = runGuarded { descrambler.descramble(bytes, headers, recipe) }) {
                    is Outcome.Success -> callback.onResult(outcome.value, null)
                    is Outcome.Failure -> callback.onResult(null, outcome.error.message)
                }
            }
        return Cancellable { job.cancel() }
    }

    /**
     * The contract says a resolver never throws, but a bug in one must not end the process on Kotlin/Native, where an
     * uncaught exception in this scope does. The picture then loads with the headers the reference declared, the same
     * fallback [PlainImageRequestResolver] gives.
     */
    private suspend fun resolveGuarded(ref: ImageRef): ImageRequest =
        try {
            resolver.resolve(ref)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            PlainImageRequestResolver.resolve(ref)
        }

    /** The gateway returns an [Outcome], but a bug in it must not become a Swift crash: cancellation is the only throw. */
    private suspend fun runGuarded(block: suspend () -> Outcome<ByteArray>): Outcome<ByteArray> =
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            Outcome.Failure(AppError.Parse(failure.message ?: "The picture could not be read."))
        }
}
