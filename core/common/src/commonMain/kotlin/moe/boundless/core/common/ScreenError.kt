package moe.boundless.core.common

/** What went wrong, in the few kinds a screen draws differently (an icon, whether to offer a browser check). */
public enum class ErrorKind {
    Input,
    Network,
    Http,
    Parse,
    Source,
    Blocked,
    Challenge,
    NotFound,
    Storage,
}

/**
 * A failure as a screen state holds it: a [message] safe to show as written, its [kind], and for a security check the
 * [challengeOrigin] the engine already verified against the source's allowed hosts. Built from an [AppError] so no view
 * ever sees the sealed hierarchy.
 */
public data class ScreenError(
    val message: String,
    val kind: ErrorKind,
    val challengeOrigin: String? = null,
)

/** The state holder's view of this failure. */
public fun AppError.toScreenError(): ScreenError =
    when (this) {
        is AppError.InvalidInput -> ScreenError(message, ErrorKind.Input)
        is AppError.Network -> ScreenError(message, ErrorKind.Network)
        is AppError.Http -> ScreenError(message, ErrorKind.Http)
        is AppError.Parse -> ScreenError(message, ErrorKind.Parse)
        is AppError.Source -> ScreenError(message, ErrorKind.Source)
        is AppError.Blocked -> ScreenError(message, ErrorKind.Blocked)
        is AppError.Challenge -> ScreenError(message, ErrorKind.Challenge, challengeOrigin = origin)
        is AppError.NotFound -> ScreenError(message, ErrorKind.NotFound)
        is AppError.Storage -> ScreenError(message, ErrorKind.Storage)
    }
