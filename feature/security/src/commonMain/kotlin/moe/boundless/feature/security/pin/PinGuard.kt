package moe.boundless.feature.security.pin

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.security.LockoutState
import moe.boundless.core.model.security.PinLockout
import moe.boundless.core.preferences.LockoutStore
import moe.boundless.core.security.PinVault
import kotlin.time.Clock
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** What checking a guess found. */
internal sealed interface PinCheck {
    data object Matched : PinCheck

    /** Wrong. [lockedForMillis] is the lockout it earned, or null when the guess is still free. */
    data class Wrong(
        val lockedForMillis: Long?,
    ) : PinCheck

    /** Refused without looking at the PIN: the guess count has earned a lockout that is still running. */
    data class LockedOut(
        val remainingMillis: Long,
    ) : PinCheck

    /** There is no PIN to check against, so no guess can succeed. */
    data object NoRecord : PinCheck
}

/**
 * Checks guesses against the PIN of one lock and keeps its lockout ladder. A guess during a lockout is refused before the PIN is
 * touched, so a wrong one never gets a fast retry; a correct one clears the count; a wrong one advances it and stores it at once,
 * so quitting the app does not reset it.
 */
internal class PinGuard(
    private val vault: PinVault,
    private val lockouts: LockoutStore,
    private val clock: Clock,
    private val monotonic: TimeSource = TimeSource.Monotonic,
) {
    // The deadline the running process has seen, with a monotonic mark of when. It keeps a lockout alive when the wall clock is
    // set forward. Across a restart only the stored deadline is left, so the wall clock decides there.
    private var anchoredUntil: Long? = null
    private var anchoredMark: TimeMark? = null
    private var anchoredRemaining: Long = 0

    suspend fun hasRecord(): Boolean = vault.hasRecord()

    /** Milliseconds of lockout left now, zero when there is none. */
    suspend fun lockoutRemainingMillis(): Long = remaining(lockouts.lockout())

    suspend fun check(pin: String): PinCheck {
        val now = now()
        val state = lockouts.lockout()
        val left = remaining(state)
        if (left > 0) return PinCheck.LockedOut(left)
        if (!vault.hasRecord()) return PinCheck.NoRecord
        if (vault.matches(pin)) {
            if (state.isDirty) lockouts.setLockout(LockoutState())
            return PinCheck.Matched
        }
        val next = state.afterWrongPin(now)
        lockouts.setLockout(next)
        val earned = remaining(next)
        return PinCheck.Wrong(if (earned > 0) earned else null)
    }

    // The wall clock reading, capped at the longest rung so a clock set far back cannot lock for years, and never below what the
    // monotonic mark says is left.
    private fun remaining(state: LockoutState): Long {
        val until = state.lockedUntilEpochMillis
        if (until == null) {
            anchoredUntil = null
            anchoredMark = null
            return 0
        }
        val wall = state.remainingMillis(now()).coerceAtMost(PinLockout.MAX_DURATION_MILLIS)
        val mark = anchoredMark
        if (until != anchoredUntil || mark == null) {
            anchoredUntil = until
            anchoredMark = monotonic.markNow()
            anchoredRemaining = wall
            return wall
        }
        val steady = (anchoredRemaining - mark.elapsedNow().inWholeMilliseconds).coerceAtLeast(0)
        return maxOf(wall, steady)
    }

    suspend fun set(pin: String): Outcome<Unit> = vault.set(pin)

    /** Forgets the PIN and the lockout with it. */
    suspend fun clear(): Outcome<Unit> {
        lockouts.setLockout(LockoutState())
        return vault.clear()
    }

    private fun now(): Long = clock.now().toEpochMilliseconds()
}
