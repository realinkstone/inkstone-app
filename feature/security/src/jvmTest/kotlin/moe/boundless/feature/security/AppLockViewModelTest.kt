package moe.boundless.feature.security

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.model.security.AppLockSettings
import moe.boundless.core.model.security.ScreenshotPolicy
import moe.boundless.feature.security.applock.AppLockEvent
import moe.boundless.feature.security.applock.AppLockStage
import moe.boundless.feature.security.applock.AppLockViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AppLockViewModelTest {
    private fun pageTest(
        auth: FakeDeviceAuth = FakeDeviceAuth(),
        initial: AppLockSettings = AppLockSettings(),
        block: suspend TestScope.(LockRig, AppLockViewModel) -> Unit,
    ) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val rig = LockRig(dispatcher, initial, auth = auth)
            val model = AppLockViewModel(rig.preferences, rig.guard, auth, OneDispatcher(dispatcher))
            runCurrent()
            block(rig, model)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun TestScope.type(
        model: AppLockViewModel,
        digits: String,
    ) {
        for (c in digits) {
            model.onEvent(AppLockEvent.Digit(c.digitToInt()))
            runCurrent()
        }
    }

    @Test
    fun `the page shows the stored settings and the biometric name`() =
        pageTest(initial = AppLockSettings(isEnabled = true, graceMinutes = 15)) { _, model ->
            val state = model.state.value
            assertTrue(state.isLoaded)
            assertTrue(state.isEnabled)
            assertEquals(15, state.graceMinutes)
            assertEquals("Face ID", state.biometricName)
            assertTrue(state.biometricAvailable)
        }

    @Test
    fun `turning the lock on asks for a PIN twice and then turns it on`() =
        pageTest { rig, model ->
            model.onEvent(AppLockEvent.SetEnabled(true))
            runCurrent()
            assertEquals(AppLockStage.CreatingPin, model.state.value.stage)
            assertFalse(rig.preferences.now.isEnabled)
            type(model, "2468")
            assertTrue(model.state.value.confirming)
            assertEquals(0, model.state.value.dots)
            type(model, "2468")
            assertEquals(AppLockStage.Settings, model.state.value.stage)
            assertTrue(rig.preferences.now.isEnabled)
            assertTrue(rig.vault.matches("2468"))
        }

    @Test
    fun `a mismatch starts the pad over with a message and saves nothing`() =
        pageTest { rig, model ->
            model.onEvent(AppLockEvent.SetEnabled(true))
            runCurrent()
            type(model, "2468")
            type(model, "2469")
            val state = model.state.value
            assertEquals(SecurityTexts.MISMATCH, state.error)
            assertFalse(state.confirming)
            assertFalse(rig.guard.hasRecord())
            assertFalse(rig.preferences.now.isEnabled)
        }

    @Test
    fun `cancelling the pad leaves the lock off`() =
        pageTest { rig, model ->
            model.onEvent(AppLockEvent.SetEnabled(true))
            runCurrent()
            type(model, "24")
            model.onEvent(AppLockEvent.CancelPin)
            runCurrent()
            val state = model.state.value
            assertEquals(AppLockStage.Settings, state.stage)
            assertEquals(0, state.dots)
            assertFalse(rig.preferences.now.isEnabled)
        }

    @Test
    fun `changing the PIN replaces it and keeps the lock on`() =
        pageTest(initial = AppLockSettings(isEnabled = true)) { rig, model ->
            rig.guard.set("1111")
            model.onEvent(AppLockEvent.StartChangePin)
            runCurrent()
            assertEquals(AppLockStage.ChangingPin, model.state.value.stage)
            type(model, "9876")
            type(model, "9876")
            assertTrue(rig.vault.matches("9876"))
            assertFalse(rig.vault.matches("1111"))
            assertTrue(rig.preferences.now.isEnabled)
        }

    @Test
    fun `turning the lock off forgets the PIN`() =
        pageTest(initial = AppLockSettings(isEnabled = true)) { rig, model ->
            rig.guard.set("1111")
            model.onEvent(AppLockEvent.SetEnabled(false))
            runCurrent()
            assertFalse(rig.preferences.now.isEnabled)
            assertFalse(rig.guard.hasRecord())
        }

    @Test
    fun `every switch is written at once`() =
        pageTest { rig, model ->
            model.onEvent(AppLockEvent.SetUseBiometric(false))
            model.onEvent(AppLockEvent.SetGrace(AppLockSettings.GRACE_ALWAYS))
            model.onEvent(AppLockEvent.SetHideInAppSwitcher(true))
            model.onEvent(AppLockEvent.SetScreenshotPolicy(ScreenshotPolicy.BlockAlways))
            runCurrent()
            val settings = rig.preferences.now
            assertFalse(settings.useBiometric)
            assertEquals(AppLockSettings.GRACE_ALWAYS, settings.graceMinutes)
            assertTrue(settings.hideInAppSwitcher)
            assertEquals(ScreenshotPolicy.BlockAlways, settings.screenshotPolicy)
            assertNull(model.state.value.error)
        }
}
