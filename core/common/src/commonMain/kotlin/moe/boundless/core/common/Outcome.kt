package moe.boundless.core.common

/**
 * The result of an operation that can fail for a reason the reader should hear about. Used instead of exceptions
 * across module boundaries, so a failure is always handled and never escapes into Swift as a crash.
 */
public sealed interface Outcome<out T> {
    public data class Success<out T>(
        val value: T,
    ) : Outcome<T>

    public data class Failure(
        val error: AppError,
    ) : Outcome<Nothing>
}

public inline fun <T, R> Outcome<T>.map(transform: (T) -> R): Outcome<R> =
    when (this) {
        is Outcome.Success -> Outcome.Success(transform(value))
        is Outcome.Failure -> this
    }

public inline fun <T, R> Outcome<T>.flatMap(transform: (T) -> Outcome<R>): Outcome<R> =
    when (this) {
        is Outcome.Success -> transform(value)
        is Outcome.Failure -> this
    }

public inline fun <T, R> Outcome<T>.fold(
    onSuccess: (T) -> R,
    onFailure: (AppError) -> R,
): R =
    when (this) {
        is Outcome.Success -> onSuccess(value)
        is Outcome.Failure -> onFailure(error)
    }

public fun <T> Outcome<T>.getOrNull(): T? = (this as? Outcome.Success)?.value
