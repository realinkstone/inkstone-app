package moe.boundless.data.library.sql

import kotlinx.coroutines.CancellationException
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome

/** The sentence a screen shows when the database refuses a write. The detail goes to the log, not to the reader. */
internal const val STORAGE_FAILURE: String = "Your library could not be saved. Try again."

/**
 * Runs a database block and turns a failure into an [Outcome], so nothing throws across the module (design section 4).
 * Cancellation is never swallowed.
 */
internal inline fun <T> storage(block: () -> T): Outcome<T> =
    try {
        Outcome.Success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (
        @Suppress("TooGenericExceptionCaught") failure: Exception,
    ) {
        Outcome.Failure(AppError.Storage(STORAGE_FAILURE))
    }
