package moe.boundless.data.social

import moe.boundless.core.common.AppError
import moe.boundless.core.model.community.BarCheck

/**
 * Why a community call did not work, by the server's own error code. A screen reads the type to choose its words from the
 * Messages table; [message] is the server's English text, a fallback only. [code] is the contract's word.
 */
public sealed interface CommunityError {
    public val code: String
    public val message: String

    /** The reader is not signed in, or the token ran out. */
    public data class Unauthorized(
        override val message: String = "",
    ) : CommunityError {
        override val code: String get() = "unauthorized"
    }

    public data class Forbidden(
        override val message: String = "",
    ) : CommunityError {
        override val code: String get() = "forbidden"
    }

    public data class NotFound(
        override val message: String = "",
    ) : CommunityError {
        override val code: String get() = "not_found"
    }

    /** Left or removed lately. [untilMillis] is when the door opens again, when the server said. */
    public data class Cooldown(
        val untilMillis: Long?,
        override val message: String = "",
    ) : CommunityError {
        override val code: String get() = "cooldown"
    }

    public data class Banned(
        override val message: String = "",
    ) : CommunityError {
        override val code: String get() = "banned"
    }

    /** The reader misses a bar. [checks] says which and by how much. */
    public data class BarsNotMet(
        val checks: List<BarCheck>,
        override val message: String = "",
    ) : CommunityError {
        override val code: String get() = "bars_not_met"
    }

    /** The guild is full. Joining an open guild then puts the reader on its waitlist. */
    public data class Full(
        override val message: String = "",
    ) : CommunityError {
        override val code: String get() = "full"
    }

    /** A request is already waiting. */
    public data class Pending(
        override val message: String = "",
    ) : CommunityError {
        override val code: String get() = "pending"
    }

    /** The leader cannot leave before handing the guild on. */
    public data class Leader(
        override val message: String = "",
    ) : CommunityError {
        override val code: String get() = "leader"
    }

    /** Too many of something, such as pending requests. [retryAfterSeconds] is set when the server named a wait. */
    public data class Limit(
        val retryAfterSeconds: Int?,
        override val message: String = "",
    ) : CommunityError {
        override val code: String get() = "limit"
    }

    /** The text tripped the filter. [field] names the input, when the server did. */
    public data class Filtered(
        val field: String?,
        override val message: String = "",
    ) : CommunityError {
        override val code: String get() = "filtered"
    }

    public data class Invalid(
        override val message: String = "",
        /** The input the server refused, when it named one. */
        val field: String? = null,
    ) : CommunityError {
        override val code: String get() = "invalid"
    }

    /** The guild has all the ranks its founder level allows. */
    public data class RankLimit(
        override val message: String = "",
    ) : CommunityError {
        override val code: String get() = "rank_limit"
    }

    /** The other reader takes no friend requests. */
    public data class NotAccepting(
        override val message: String = "",
    ) : CommunityError {
        override val code: String get() = "not_accepting"
    }

    /** A nudge to this friend already went today. */
    public data class NudgeToday(
        override val message: String = "",
    ) : CommunityError {
        override val code: String get() = "nudge_today"
    }

    /** The title is rated Restricted and cannot be shared. */
    public data class Restricted(
        override val message: String = "",
    ) : CommunityError {
        override val code: String get() = "restricted"
    }

    /** A code this app does not know yet. */
    public data class Other(
        override val code: String,
        val status: Int,
        override val message: String = "",
    ) : CommunityError

    /** No usable answer came: offline, a firewall page, or an answer that could not be read. */
    public data class Failed(
        val error: AppError,
    ) : CommunityError {
        override val code: String get() = "failed"
        override val message: String get() = error.message
    }
}

/** A community call's result: the value, or a [CommunityError] a screen can act on. */
public sealed interface CommunityResult<out T> {
    public data class Success<out T>(
        val value: T,
    ) : CommunityResult<T>

    public data class Failure(
        val error: CommunityError,
    ) : CommunityResult<Nothing>
}

public inline fun <T, R> CommunityResult<T>.map(transform: (T) -> R): CommunityResult<R> =
    when (this) {
        is CommunityResult.Success -> CommunityResult.Success(transform(value))
        is CommunityResult.Failure -> this
    }

public inline fun <T, R> CommunityResult<T>.fold(
    onSuccess: (T) -> R,
    onFailure: (CommunityError) -> R,
): R =
    when (this) {
        is CommunityResult.Success -> onSuccess(value)
        is CommunityResult.Failure -> onFailure(error)
    }

public fun <T> CommunityResult<T>.getOrNull(): T? = (this as? CommunityResult.Success)?.value
