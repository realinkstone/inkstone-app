package moe.boundless.feature.security

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.security.AppLockSettings
import moe.boundless.feature.security.lock.LockEvent
import moe.boundless.feature.security.lock.LockPhase
import moe.boundless.feature.security.lock.LockUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class AppLockGateTest {
    private fun gateTest(
        settings: AppLockSettings = AppLockSettings(isEnabled = true, useBiometric = false),
        auth: FakeDeviceAuth = FakeDeviceAuth(),
        pin: String? = "1234",
        saved: Boolean = true,
        block: suspend TestScope.(LockRig) -> Unit,
    ) = runTest {
        val dispatcher: CoroutineDispatcher = StandardTestDispatcher(testScheduler)
        val rig = LockRig(dispatcher, settings, saved, auth)
        if (pin != null) rig.guard.set(pin)
        block(rig)
    }

    private suspend fun TestScope.start(rig: LockRig): LockUiState {
        rig.gate.start()
        runCurrent()
        return rig.gate.state.value
    }

    private suspend fun TestScope.type(
        rig: LockRig,
        digits: String,
    ) {
        for (c in digits) {
            rig.gate.onEvent(LockEvent.Digit(c.digitToInt()))
            runCurrent()
        }
    }

    @Test
    fun `the app is covered until the settings are read`() =
        gateTest { rig ->
            assertTrue(rig.gate.state.value.blocksApp)
            assertFalse(rig.gate.state.value.resolved)
        }

    @Test
    fun `with the lock off the app opens at once`() =
        gateTest(settings = AppLockSettings()) { rig ->
            val state = start(rig)
            assertTrue(state.resolved)
            assertFalse(state.blocksApp)
        }

    @Test
    fun `with the lock on a cold launch shows the PIN pad`() =
        gateTest { rig ->
            val state = start(rig)
            assertTrue(state.isLocked)
            assertEquals(LockPhase.Pin, state.phase)
            assertTrue(state.blocksApp)
        }

    @Test
    fun `the right PIN unlocks and clears the dots`() =
        gateTest { rig ->
            start(rig)
            type(rig, "123")
            assertEquals(3, rig.gate.state.value.dots)
            type(rig, "4")
            val state = rig.gate.state.value
            assertFalse(state.isLocked)
            assertEquals(0, state.dots)
        }

    @Test
    fun `a wrong PIN says so, clears the dots and stays locked`() =
        gateTest { rig ->
            start(rig)
            type(rig, "0000")
            val state = rig.gate.state.value
            assertTrue(state.isLocked)
            assertEquals(0, state.dots)
            assertEquals(SecurityTexts.WRONG_PIN, state.message)
        }

    @Test
    fun `the fifth wrong PIN locks the pad with a counting notice`() =
        gateTest { rig ->
            start(rig)
            repeat(5) { type(rig, "0000") }
            var state = rig.gate.state.value
            assertTrue(state.keypadLocked)
            assertEquals(SecurityTexts.lockedOut(30_000), state.message)
            rig.gate.onEvent(LockEvent.Digit(1))
            runCurrent()
            assertEquals(0, rig.gate.state.value.dots)
            rig.clock.advance(10.seconds)
            advanceTimeBy(1_100)
            state = rig.gate.state.value
            assertEquals(SecurityTexts.lockedOut(20_000), state.message)
            rig.clock.advance(25.seconds)
            advanceTimeBy(1_100)
            state = rig.gate.state.value
            assertFalse(state.keypadLocked)
            assertNull(state.message)
        }

    @Test
    fun `a lockout that survived a restart shows on the lock screen`() =
        gateTest { rig ->
            repeat(5) { rig.guard.check("0000") }
            val state = start(rig)
            assertTrue(state.keypadLocked)
            assertEquals(SecurityTexts.lockedOut(30_000), state.message)
            // The countdown ends with the lockout, so the test scope can finish.
            rig.clock.advance(1.minutes)
            advanceTimeBy(1_100)
        }

    @Test
    fun `a biometric that succeeds unlocks`() =
        gateTest(settings = AppLockSettings(isEnabled = true, useBiometric = true)) { rig ->
            val state = start(rig)
            assertFalse(state.isLocked)
            assertEquals(listOf(false), rig.auth.prompts)
        }

    @Test
    fun `a biometric that is refused leaves the PIN pad`() =
        gateTest(
            settings = AppLockSettings(isEnabled = true, useBiometric = true),
            auth = FakeDeviceAuth(biometricOk = false),
        ) { rig ->
            val state = start(rig)
            assertTrue(state.isLocked)
            assertFalse(state.authInFlight)
        }

    @Test
    fun `no biometric is asked for when the device has none or the owner turned it off`() =
        gateTest(
            settings = AppLockSettings(isEnabled = true, useBiometric = true),
            auth = FakeDeviceAuth(available = false),
        ) { rig ->
            assertTrue(start(rig).isLocked)
            assertTrue(rig.auth.prompts.isEmpty())
        }

    @Test
    fun `the lock screen offers the biometric only when the device can be asked`() =
        gateTest(settings = AppLockSettings(isEnabled = true, useBiometric = true), auth = FakeDeviceAuth(available = false)) { rig ->
            assertFalse(start(rig).biometricAvailable)
        }

    @Test
    fun `the lock screen offers the biometric when the device has one`() =
        gateTest(
            settings = AppLockSettings(isEnabled = true, useBiometric = true),
            auth = FakeDeviceAuth(biometricOk = false),
        ) { rig ->
            assertTrue(start(rig).biometricAvailable)
        }

    @Test
    fun `coming back after the grace window locks again, a short trip does not`() =
        gateTest(settings = AppLockSettings(isEnabled = true, useBiometric = false, graceMinutes = 5)) { rig ->
            start(rig)
            type(rig, "1234")
            rig.gate.onEvent(LockEvent.LeftFront(background = true))
            runCurrent()
            rig.clock.advance(2.minutes)
            rig.gate.onEvent(LockEvent.ReturnedToFront)
            runCurrent()
            assertFalse(rig.gate.state.value.isLocked)
            rig.gate.onEvent(LockEvent.LeftFront(background = true))
            runCurrent()
            rig.clock.advance(6.minutes)
            rig.gate.onEvent(LockEvent.ReturnedToFront)
            runCurrent()
            assertTrue(rig.gate.state.value.isLocked)
        }

    @Test
    fun `a clock set back while away locks again instead of extending the grace`() =
        gateTest(settings = AppLockSettings(isEnabled = true, useBiometric = false, graceMinutes = 5)) { rig ->
            start(rig)
            type(rig, "1234")
            rig.gate.onEvent(LockEvent.LeftFront(background = true))
            runCurrent()
            rig.clock.jump((-3).hours)
            rig.gate.onEvent(LockEvent.ReturnedToFront)
            runCurrent()
            assertTrue(rig.gate.state.value.isLocked)
        }

    @Test
    fun `a clock set forward while away cannot shorten the time truly away`() =
        gateTest(settings = AppLockSettings(isEnabled = true, useBiometric = false, graceMinutes = 5)) { rig ->
            start(rig)
            type(rig, "1234")
            rig.gate.onEvent(LockEvent.LeftFront(background = true))
            runCurrent()
            rig.clock.advance(6.minutes)
            rig.clock.jump((-5).minutes)
            rig.gate.onEvent(LockEvent.ReturnedToFront)
            runCurrent()
            assertTrue(rig.gate.state.value.isLocked)
        }

    @Test
    fun `lock after always locks on every return and never does not`() =
        gateTest(settings = AppLockSettings(isEnabled = true, useBiometric = false, graceMinutes = AppLockSettings.GRACE_ALWAYS)) { rig ->
            start(rig)
            type(rig, "1234")
            rig.gate.onEvent(LockEvent.LeftFront(background = true))
            rig.gate.onEvent(LockEvent.ReturnedToFront)
            runCurrent()
            assertTrue(rig.gate.state.value.isLocked)
        }

    @Test
    fun `lock after never keeps the app open however long it was away`() =
        gateTest(settings = AppLockSettings(isEnabled = true, useBiometric = false, graceMinutes = AppLockSettings.GRACE_NEVER)) { rig ->
            start(rig)
            type(rig, "1234")
            rig.gate.onEvent(LockEvent.LeftFront(background = true))
            rig.clock.advance(600.minutes)
            rig.gate.onEvent(LockEvent.ReturnedToFront)
            runCurrent()
            assertFalse(rig.gate.state.value.isLocked)
        }

    @Test
    fun `a pause caused by the system sheet is not leaving the app`() =
        gateTest(
            settings = AppLockSettings(isEnabled = true, useBiometric = true, graceMinutes = AppLockSettings.GRACE_ALWAYS),
            auth = FakeDeviceAuth(),
        ) { rig ->
            rig.auth.onPrompt = { rig.gate.onEvent(LockEvent.LeftFront(background = false)) }
            start(rig)
            assertFalse(rig.gate.state.value.isLocked)
            rig.gate.onEvent(LockEvent.ReturnedToFront)
            runCurrent()
            assertFalse(rig.gate.state.value.isLocked)
        }

    @Test
    fun `hide in the app switcher covers the app while it is not in front, lock or no lock`() =
        gateTest(settings = AppLockSettings(hideInAppSwitcher = true)) { rig ->
            start(rig)
            assertFalse(rig.gate.state.value.coverShown)
            rig.gate.onEvent(LockEvent.LeftFront(background = false))
            runCurrent()
            assertTrue(rig.gate.state.value.coverShown)
            rig.gate.onEvent(LockEvent.ReturnedToFront)
            runCurrent()
            assertFalse(rig.gate.state.value.coverShown)
        }

    @Test
    fun `a lock with no PIN record offers a reset that turns the lock off`() =
        gateTest(pin = null) { rig ->
            val state = start(rig)
            assertEquals(LockPhase.NoRecord, state.phase)
            rig.gate.onEvent(LockEvent.AskReset)
            runCurrent()
            assertEquals(LockPhase.ConfirmingReset, rig.gate.state.value.phase)
            rig.gate.onEvent(LockEvent.CancelReset)
            runCurrent()
            assertEquals(LockPhase.NoRecord, rig.gate.state.value.phase)
            rig.gate.onEvent(LockEvent.ConfirmReset)
            runCurrent()
            assertFalse(rig.gate.state.value.isLocked)
            assertFalse(rig.settings().isEnabled)
        }

    @Test
    fun `a biometric that succeeds on a lock with no PIN turns the lock off`() =
        gateTest(settings = AppLockSettings(isEnabled = true, useBiometric = true), pin = null) { rig ->
            assertFalse(start(rig).isLocked)
            assertFalse(rig.settings().isEnabled)
        }

    @Test
    fun `forgot PIN asks the device and turns the lock off with its PIN`() =
        gateTest { rig ->
            start(rig)
            rig.gate.onEvent(LockEvent.ForgotPin)
            runCurrent()
            assertEquals(listOf(true), rig.auth.prompts)
            assertFalse(rig.gate.state.value.isLocked)
            assertFalse(rig.settings().isEnabled)
            assertFalse(rig.guard.hasRecord())
        }

    @Test
    fun `forgot PIN that the device refuses changes nothing`() =
        gateTest(auth = FakeDeviceAuth(credentialOk = false)) { rig ->
            start(rig)
            rig.gate.onEvent(LockEvent.ForgotPin)
            runCurrent()
            assertTrue(rig.gate.state.value.isLocked)
            assertTrue(rig.settings().isEnabled)
            assertTrue(rig.guard.hasRecord())
        }

    @Test
    fun `a PIN that did not carry over is replaced after the device confirms`() =
        gateTest(settings = AppLockSettings(isEnabled = true, useBiometric = false, needsNewPin = true), pin = null) { rig ->
            assertEquals(LockPhase.NeedsNewPin, start(rig).phase)
            rig.gate.onEvent(LockEvent.ForgotPin)
            runCurrent()
            assertEquals(LockPhase.ChoosingNewPin, rig.gate.state.value.phase)
            type(rig, "7531")
            assertEquals(LockPhase.ChoosingNewPinAgain, rig.gate.state.value.phase)
            type(rig, "7530")
            assertEquals(SecurityTexts.MISMATCH, rig.gate.state.value.message)
            assertEquals(LockPhase.ChoosingNewPin, rig.gate.state.value.phase)
            type(rig, "7531")
            type(rig, "7531")
            val state = rig.gate.state.value
            assertFalse(state.isLocked)
            assertTrue(rig.settings().isEnabled)
            assertFalse(rig.settings().needsNewPin)
            assertTrue(rig.vault.matches("7531"))
        }

    @Test
    fun `a PIN found with no saved settings is from an earlier install and is dropped`() =
        gateTest(settings = AppLockSettings(), saved = false) { rig ->
            start(rig)
            assertFalse(rig.guard.hasRecord())
        }

    @Test
    fun `backspace removes a digit`() =
        gateTest { rig ->
            start(rig)
            type(rig, "12")
            rig.gate.onEvent(LockEvent.Backspace)
            runCurrent()
            assertEquals(1, rig.gate.state.value.dots)
        }
}
