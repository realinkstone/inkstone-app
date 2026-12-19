package moe.boundless.core.common

/**
 * Every failure the data layer hands upward. [message] is always safe to show to the reader as written, so a
 * screen never formats an exception itself.
 */
public sealed interface AppError {
    public val message: String

    /** The reader typed something that cannot work, such as an empty or malformed URL. */
    public data class InvalidInput(
        override val message: String,
    ) : AppError

    /** The request never produced a response: offline, DNS, TLS or a timeout, including a source call that outlasted its budget. */
    public data class Network(
        override val message: String,
    ) : AppError

    /** The server answered with a status other than success. [retryAfterSeconds] is the wait a 429 or 503 asked for, when it said. */
    public data class Http(
        val status: Int,
        override val message: String,
        val retryAfterSeconds: Int? = null,
    ) : AppError

    /** The response arrived but is not what the protocol promises, such as a source result of the wrong shape. */
    public data class Parse(
        override val message: String,
    ) : AppError

    /**
     * A source's own code failed: it threw or rejected, did not load or lacks the required methods, a script ran too
     * long, or a request it made failed. A wrong shape is [Parse] and a call that outlasts its budget is [Network].
     */
    public data class Source(
        override val message: String,
    ) : AppError

    /** The app refused on purpose: a host off the source's allowlist, or a restricted source that is still locked. */
    public data class Blocked(
        override val message: String,
    ) : AppError

    /**
     * A site's security check could not be cleared for [origin]. A screen may offer to finish it in a browser. [origin]
     * is always an address the source's own allowed hosts permit: a source can throw this kind itself, so the source
     * engine checks the origin against the allowlist and reports `Source` instead when it is off the list. A screen can
     * therefore act on it without checking again.
     */
    public data class Challenge(
        val origin: String,
        override val message: String,
    ) : AppError

    /** What was asked for is not there: a source that is not installed, or an engine that was already closed. */
    public data class NotFound(
        override val message: String,
    ) : AppError

    /** The device's secure storage (Android Keystore, Apple Keychain) refused a read or a write. */
    public data class Storage(
        override val message: String,
    ) : AppError
}
