package moe.boundless.core.model.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PinLockoutTest {
    @Test
    fun noLockoutBelowFiveWrongPins() {
        for (attempts in 0..4) assertNull(PinLockout.durationMillisFor(attempts))
    }

    @Test
    fun theLadderRisesAndStaysAtTheLastRung() {
        assertEquals(30_000L, PinLockout.durationMillisFor(5))
        assertEquals(60_000L, PinLockout.durationMillisFor(6))
        assertEquals(300_000L, PinLockout.durationMillisFor(7))
        assertEquals(900_000L, PinLockout.durationMillisFor(8))
        assertEquals(1_800_000L, PinLockout.durationMillisFor(9))
        assertEquals(1_800_000L, PinLockout.durationMillisFor(40))
    }

    @Test
    fun theFifthWrongPinLocksFor30Seconds() {
        var state = LockoutState()
        repeat(4) { state = state.afterWrongPin(1_000) }
        assertFalse(state.isLockedOut(1_000))
        state = state.afterWrongPin(1_000)
        assertTrue(state.isLockedOut(1_000))
        assertEquals(30_000L, state.remainingMillis(1_000))
        assertEquals(10_000L, state.remainingMillis(21_000))
        assertFalse(state.isLockedOut(31_000))
        assertEquals(0L, state.remainingMillis(31_000))
    }

    @Test
    fun aWrongPinAfterALockoutStartsALongerOne() {
        var state = LockoutState(failedAttempts = 5, lockedUntilEpochMillis = 31_000)
        state = state.afterWrongPin(40_000)
        assertEquals(6, state.failedAttempts)
        assertEquals(100_000L, state.lockedUntilEpochMillis)
    }

    @Test
    fun aWrongPinBelowTheLadderKeepsAnEarlierDeadline() {
        val state = LockoutState(failedAttempts = 1, lockedUntilEpochMillis = null).afterWrongPin(5)
        assertNull(state.lockedUntilEpochMillis)
        assertEquals(2, state.failedAttempts)
    }

    @Test
    fun aPinIsFourDigits() {
        assertTrue(PinLockout.isWellFormed("0042"))
        assertFalse(PinLockout.isWellFormed("042"))
        assertFalse(PinLockout.isWellFormed("00420"))
        assertFalse(PinLockout.isWellFormed("12a4"))
    }

    @Test
    fun lockAfterAlwaysAsksEveryTimeAndNeverNeverDoes() {
        assertTrue(AppLockSettings(graceMinutes = AppLockSettings.GRACE_ALWAYS).relocksAfter(0))
        assertFalse(AppLockSettings(graceMinutes = AppLockSettings.GRACE_NEVER).relocksAfter(Long.MAX_VALUE))
    }

    @Test
    fun aGraceWindowSkipsAShortTripOnly() {
        val settings = AppLockSettings(graceMinutes = 5)
        assertFalse(settings.relocksAfter(5 * 60_000L))
        assertTrue(settings.relocksAfter(5 * 60_000L + 1))
    }
}
