package moe.boundless.feature.security

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.model.security.AppLockSettings
import moe.boundless.feature.security.lock.AppLockGate
import moe.boundless.feature.security.lock.LockEvent
import moe.boundless.feature.security.lock.LockPhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class AppLockGateExpectedAbsenceTest {
    private val always = AppLockSettings(isEnabled = true, useBiometric = false, graceMinutes = AppLockSettings.GRACE_ALWAYS)

    private fun rigTest(
        settings: AppLockSettings = always,
        pin: String? = "1234",
        auth: FakeDeviceAuth = FakeDeviceAuth(),
        block: suspend TestScope.(LockRig) -> Unit,
    ) = runTest {
        val dispatcher: CoroutineDispatcher = StandardTestDispatcher(testScheduler)
        val rig = LockRig(dispatcher, settings, true, auth)
        if (pin != null) rig.guard.set(pin)
        rig.gate.start()
        runCurrent()
        block(rig)
    }

    private suspend fun TestScope.unlock(rig: LockRig) {
        for (c in "1234") {
            rig.gate.onEvent(LockEvent.Digit(c.digitToInt()))
            runCurrent()
        }
        assertFalse(rig.gate.state.value.isLocked)
    }

    private fun TestScope.away(
        rig: LockRig,
        gone: kotlin.time.Duration,
    ) {
        rig.gate.onEvent(LockEvent.LeftFront(background = true))
        rig.clock.advance(gone)
        rig.gate.onEvent(LockEvent.ReturnedToFront)
        runCurrent()
    }

    @Test
    fun `an expected absence does not relock with Lock After Always`() =
        rigTest { rig ->
            unlock(rig)
            rig.gate.expectAbsence()
            away(rig, 20.seconds)
            assertFalse(rig.gate.state.value.isLocked)
        }

    @Test
    fun `an expected absence past two minutes relocks`() =
        rigTest { rig ->
            unlock(rig)
            rig.gate.expectAbsence()
            away(rig, 3.minutes)
            assertTrue(rig.gate.state.value.isLocked)
        }

    @Test
    fun `the expectation is used once`() =
        rigTest { rig ->
            unlock(rig)
            rig.gate.expectAbsence()
            away(rig, 5.seconds)
            assertFalse(rig.gate.state.value.isLocked)
            away(rig, 5.seconds)
            assertTrue(rig.gate.state.value.isLocked)
        }

    @Test
    fun `an expectation older than two minutes at the time of leaving is ignored`() =
        rigTest { rig ->
            unlock(rig)
            rig.gate.expectAbsence()
            rig.clock.advance(3.minutes)
            away(rig, 5.seconds)
            assertTrue(rig.gate.state.value.isLocked)
        }

    @Test
    fun `without an expectation Always still relocks`() =
        rigTest { rig ->
            unlock(rig)
            away(rig, 5.seconds)
            assertTrue(rig.gate.state.value.isLocked)
        }

    @Test
    fun `confirming a reset with no PIN record asks the device first`() =
        rigTest(pin = null, auth = FakeDeviceAuth(credentialOk = false)) { rig ->
            assertEquals(LockPhase.NoRecord, rig.gate.state.value.phase)
            rig.gate.onEvent(LockEvent.AskReset)
            rig.gate.onEvent(LockEvent.ConfirmReset)
            runCurrent()
            assertEquals(listOf(true), rig.auth.prompts)
            assertTrue(rig.gate.state.value.isLocked)
            assertTrue(rig.settings().isEnabled)
        }

    @Test
    fun `confirming a reset with no PIN record after the device agrees turns the lock off`() =
        rigTest(pin = null) { rig ->
            rig.gate.onEvent(LockEvent.AskReset)
            rig.gate.onEvent(LockEvent.ConfirmReset)
            runCurrent()
            assertEquals(listOf(true), rig.auth.prompts)
            assertFalse(rig.gate.state.value.isLocked)
            assertFalse(rig.settings().isEnabled)
        }

    @Test
    fun `a device with nothing to ask resets without a prompt`() =
        rigTest(pin = null, auth = FakeDeviceAuth(available = false)) { rig ->
            rig.gate.onEvent(LockEvent.AskReset)
            rig.gate.onEvent(LockEvent.ConfirmReset)
            runCurrent()
            assertEquals(emptyList(), rig.auth.prompts)
            assertFalse(rig.gate.state.value.isLocked)
        }

    @Test
    fun `a stop reaches the background listener and a pause does not`() =
        runTest {
            val dispatcher: CoroutineDispatcher = StandardTestDispatcher(testScheduler)
            val rig = LockRig(dispatcher, AppLockSettings())
            var stops = 0
            val gate =
                AppLockGate(
                    rig.preferences,
                    rig.guard,
                    rig.auth,
                    rig.clock,
                    OneDispatcher(dispatcher),
                    NoErrorLog,
                    rig.clock.monotonic,
                    onBackground = { stops++ },
                )
            gate.onEvent(LockEvent.LeftFront(background = false))
            assertEquals(0, stops)
            gate.onEvent(LockEvent.LeftFront(background = true))
            assertEquals(1, stops)
        }
}
