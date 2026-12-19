package moe.boundless.feature.security

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.security.LockoutState
import moe.boundless.core.model.security.PinLockout
import moe.boundless.core.security.PinVault
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.FakeSecretStore
import moe.boundless.feature.security.pin.PinCheck
import moe.boundless.feature.security.pin.PinGuard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

class PinGuardTest {
    private val clock = FakeClock()
    private val preferences = FakeAppLockPreferences()
    private val vault = PinVault(FakeSecretStore(), CountingRandom(), "app_lock")
    private val guard = PinGuard(vault, preferences, clock, clock.monotonic)

    @Test
    fun `with no PIN every guess is refused as no record`() =
        runTest {
            assertEquals(PinCheck.NoRecord, guard.check("1234"))
            assertEquals(LockoutState(), preferences.lockout())
        }

    @Test
    fun `a correct guess clears earlier wrong ones`() =
        runTest {
            guard.set("1234")
            repeat(3) { guard.check("0000") }
            assertEquals(3, preferences.lockout().failedAttempts)
            assertEquals(PinCheck.Matched, guard.check("1234"))
            assertEquals(LockoutState(), preferences.lockout())
        }

    @Test
    fun `the fifth wrong guess locks and a correct one is then refused unread`() =
        runTest {
            guard.set("1234")
            repeat(4) { assertEquals(PinCheck.Wrong(null), guard.check("0000")) }
            assertEquals(PinCheck.Wrong(30_000), guard.check("0000"))
            val during = guard.check("1234")
            assertIs<PinCheck.LockedOut>(during)
            assertEquals(30_000, during.remainingMillis)
            assertEquals(5, preferences.lockout().failedAttempts)
        }

    @Test
    fun `a correct guess works again once the lockout has passed`() =
        runTest {
            guard.set("1234")
            repeat(5) { guard.check("0000") }
            clock.advance(31.seconds)
            assertEquals(PinCheck.Matched, guard.check("1234"))
            assertEquals(LockoutState(), preferences.lockout())
        }

    @Test
    fun `a wrong guess after a lockout starts a longer one`() =
        runTest {
            guard.set("1234")
            repeat(5) { guard.check("0000") }
            clock.advance(31.seconds)
            assertEquals(PinCheck.Wrong(60_000), guard.check("0000"))
        }

    @Test
    fun `the remaining lockout counts down with the clock`() =
        runTest {
            guard.set("1234")
            repeat(5) { guard.check("0000") }
            assertEquals(30_000, guard.lockoutRemainingMillis())
            clock.advance(10.seconds)
            assertEquals(20_000, guard.lockoutRemainingMillis())
        }

    @Test
    fun `clearing forgets the PIN and the lockout`() =
        runTest {
            guard.set("1234")
            repeat(5) { guard.check("0000") }
            guard.clear()
            assertFalse(guard.hasRecord())
            assertEquals(LockoutState(), preferences.lockout())
            assertTrue(guard.check("1234") is PinCheck.NoRecord)
        }

    @Test
    fun `setting the date forward does not clear a lockout the process has seen`() =
        runTest {
            guard.set("1234")
            repeat(5) { guard.check("0000") }
            clock.jump(10.hours)
            assertEquals(30_000, guard.lockoutRemainingMillis())
            assertIs<PinCheck.LockedOut>(guard.check("1234"))
            clock.advance(31.seconds)
            assertEquals(PinCheck.Matched, guard.check("1234"))
        }

    @Test
    fun `setting the date back never locks longer than the top rung`() =
        runTest {
            guard.set("1234")
            repeat(5) { guard.check("0000") }
            clock.jump((-5).hours)
            assertEquals(PinLockout.MAX_DURATION_MILLIS, guard.lockoutRemainingMillis())
        }
}
