package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** Where a site stands when its last check did not clear. */
internal enum class Setback {
    /** Only a person can finish the check. */
    NeedsYou,

    /** The check ran and could not finish, and a person would not have helped. */
    Failed,
}

/** One site's last setback: [strikes] counts them in a row, and [sinceEpochMillis] is when the latest one happened. */
internal data class Standing(
    val setback: Setback,
    val sinceEpochMillis: Long,
    val strikes: Int,
)

/**
 * What the app remembers about sites whose check did not clear, so it stops opening a hidden browser for a site it already
 * knows needs a person or is failing. In memory only: a relaunch tries every site afresh, which is also what Reset Security
 * Check Memory does on demand.
 *
 * A site that needs a person is left alone for [NEEDS_YOU_LIFETIME], or for [OPEN_BROWSER_GAP] when Open the Browser for Me
 * is on, because then the next request is meant to put the check in front of the reader. A site that failed backs off for
 * longer each time in a row.
 */
internal class SecurityStatusBoard(
    private val clock: Clock,
) {
    private val standings = MutableStateFlow<Map<String, Standing>>(emptyMap())

    val all: Flow<Map<String, Standing>> = standings.asStateFlow()

    fun standingOf(origin: String): Standing? = standings.value[origin]

    fun needsYou(origin: String) = record(origin, Setback.NeedsYou)

    fun failed(origin: String) = record(origin, Setback.Failed)

    /** The site cleared, or the reader forgot it: nothing is held against it any more. */
    fun clear(origin: String) = standings.update { it - origin }

    fun reset() {
        standings.value = emptyMap()
    }

    /** True while the site's last setback is recent enough that a new hidden attempt would only repeat it. */
    fun holds(
        origin: String,
        browserMayOpen: Boolean,
    ): Boolean {
        val standing = standings.value[origin] ?: return false
        return clock.now().toEpochMilliseconds() - standing.sinceEpochMillis < windowOf(standing, browserMayOpen).inWholeMilliseconds
    }

    /** When the site is tried again, for the inbox to say. */
    fun retryAtEpochMillis(
        standing: Standing,
        browserMayOpen: Boolean,
    ): Long = standing.sinceEpochMillis + windowOf(standing, browserMayOpen).inWholeMilliseconds

    private fun windowOf(
        standing: Standing,
        browserMayOpen: Boolean,
    ): Duration =
        when (standing.setback) {
            Setback.NeedsYou -> if (browserMayOpen) OPEN_BROWSER_GAP else NEEDS_YOU_LIFETIME
            Setback.Failed -> FAILED_BACKOFFS[minOf(standing.strikes, FAILED_BACKOFFS.size) - 1]
        }

    private fun record(
        origin: String,
        setback: Setback,
    ) {
        val now = clock.now().toEpochMilliseconds()
        standings.update { held ->
            val before = held[origin]
            val strikes = if (before?.setback == setback) before.strikes + 1 else 1
            held + (origin to Standing(setback, now, strikes))
        }
    }

    private companion object {
        val NEEDS_YOU_LIFETIME: Duration = 20.minutes
        val OPEN_BROWSER_GAP: Duration = 2.minutes
        val FAILED_BACKOFFS: List<Duration> = listOf(2.minutes, 5.minutes, 15.minutes, 30.minutes)
    }
}
