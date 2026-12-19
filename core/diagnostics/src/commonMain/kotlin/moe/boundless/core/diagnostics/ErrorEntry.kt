package moe.boundless.core.diagnostics

import moe.boundless.core.common.LogLevel

/**
 * One problem in the error log. A message that repeats back to back within a minute is one entry with a [count] and the time it was
 * last [lastSeenEpochMillis], not a hundred lines.
 */
public data class ErrorEntry(
    /** Stable for the life of the process, so a list can key its rows. */
    val id: Long,
    val level: LogLevel,
    val message: String,
    val firstSeenEpochMillis: Long,
    val lastSeenEpochMillis: Long,
    val count: Int = 1,
    /** The id of the installed source the problem came from, or null when it is the app's own. */
    val source: String? = null,
)
