package moe.boundless.feature.security

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.model.security.ParentalDefaults
import moe.boundless.core.model.security.ParentalSettings
import moe.boundless.core.security.PinVault
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.FakeSecretStore
import moe.boundless.feature.security.parental.ParentalControlsViewModel
import moe.boundless.feature.security.parental.ParentalEvent
import moe.boundless.feature.security.parental.ParentalPending
import moe.boundless.feature.security.parental.ParentalSession
import moe.boundless.feature.security.parental.ParentalStage
import moe.boundless.feature.security.parental.ParentalVerify
import moe.boundless.feature.security.pin.PinGuard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ParentalControlsViewModelTest {
    private class Rig(
        dispatcher: kotlinx.coroutines.CoroutineDispatcher,
        initial: ParentalSettings,
        val auth: FakeDeviceAuth,
    ) {
        val clock = FakeClock()
        val preferences = FakeParentalPreferences(initial)
        val vault = PinVault(FakeSecretStore(), CountingRandom(), "parental_controls")
        val guard = PinGuard(vault, preferences, clock, clock.monotonic)
        val session = ParentalSession()
        val dispatchers = OneDispatcher(dispatcher)

        fun model() = ParentalControlsViewModel(preferences, guard, session, auth, dispatchers)
    }

    private fun pageTest(
        initial: ParentalSettings = ParentalSettings(),
        auth: FakeDeviceAuth = FakeDeviceAuth(),
        pin: String? = null,
        unlocked: Boolean = false,
        block: suspend TestScope.(Rig, ParentalControlsViewModel) -> Unit,
    ) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val rig = Rig(dispatcher, initial, auth)
            if (pin != null) rig.guard.set(pin)
            if (unlocked) rig.session.unlock()
            val model = rig.model()
            runCurrent()
            block(rig, model)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun TestScope.type(
        model: ParentalControlsViewModel,
        digits: String,
    ) {
        for (c in digits) {
            model.onEvent(ParentalEvent.Digit(c.digitToInt()))
            runCurrent()
        }
    }

    @Test
    fun `nothing set up shows the setup page`() = pageTest { _, model -> assertEquals(ParentalStage.Setup, model.state.value.stage) }

    @Test
    fun `a PIN with no unlock in this run shows the locked page`() =
        pageTest(pin = "1234") { _, model -> assertEquals(ParentalStage.Locked, model.state.value.stage) }

    @Test
    fun `an unlock earlier in this run goes straight to the settings`() =
        pageTest(pin = "1234", unlocked = true) { _, model -> assertEquals(ParentalStage.Unlocked, model.state.value.stage) }

    @Test
    fun `setting up chooses a PIN twice, seeds the blocklist and unlocks`() =
        pageTest { rig, model ->
            model.onEvent(ParentalEvent.StartSetup)
            runCurrent()
            assertEquals(ParentalStage.CreatingPin, model.state.value.stage)
            type(model, "4321")
            assertTrue(model.state.value.confirming)
            type(model, "4321")
            assertEquals(ParentalStage.Unlocked, model.state.value.stage)
            assertEquals(ParentalDefaults.BLOCKED_KEYWORDS, rig.preferences.now.blockedKeywords)
            assertTrue(rig.session.unlocked.value)
            assertTrue(rig.vault.matches("4321"))
        }

    @Test
    fun `a mismatch starts over and saves nothing`() =
        pageTest { rig, model ->
            model.onEvent(ParentalEvent.StartSetup)
            runCurrent()
            type(model, "4321")
            type(model, "4322")
            assertEquals(SecurityTexts.MISMATCH, model.state.value.error)
            assertFalse(rig.guard.hasRecord())
        }

    @Test
    fun `cancelling a first setup goes back to the setup page`() =
        pageTest { _, model ->
            model.onEvent(ParentalEvent.StartSetup)
            runCurrent()
            model.onEvent(ParentalEvent.CancelPin)
            runCurrent()
            assertEquals(ParentalStage.Setup, model.state.value.stage)
        }

    @Test
    fun `the right PIN unlocks and a wrong one says incorrect`() =
        pageTest(pin = "1234") { rig, model ->
            type(model, "0000")
            assertEquals(SecurityTexts.INCORRECT_PIN, model.state.value.error)
            assertEquals(ParentalStage.Locked, model.state.value.stage)
            type(model, "1234")
            assertEquals(ParentalStage.Unlocked, model.state.value.stage)
            assertTrue(rig.session.unlocked.value)
        }

    @Test
    fun `five wrong PINs lock the pad with a notice, which counts down`() =
        pageTest(pin = "1234") { rig, model ->
            repeat(5) { type(model, "0000") }
            var state = model.state.value
            assertTrue(state.keypadLocked)
            assertEquals(SecurityTexts.lockedOut(30_000), state.error)
            type(model, "1234")
            assertEquals(ParentalStage.Locked, model.state.value.stage)
            rig.clock.advance(31.minutes)
            advanceTimeBy(1_100)
            state = model.state.value
            assertFalse(state.keypadLocked)
            assertNull(state.error)
        }

    @Test
    fun `the settings write at once and keywords are normalized`() =
        pageTest(pin = "1234", unlocked = true) { rig, model ->
            model.onEvent(ParentalEvent.SetReadingHours(true))
            model.onEvent(ParentalEvent.SetStart(420))
            model.onEvent(ParentalEvent.SetEnd(1260))
            model.onEvent(ParentalEvent.AddKeyword("  Gore "))
            model.onEvent(ParentalEvent.AddKeyword("gore"))
            runCurrent()
            assertEquals(ParentalSettings(true, 420, 1260, listOf("gore")), rig.preferences.now)
            model.onEvent(ParentalEvent.RemoveKeyword("gore"))
            runCurrent()
            assertEquals(emptyList(), model.state.value.keywords)
        }

    @Test
    fun `changing the PIN replaces it and keeps the settings`() =
        pageTest(initial = ParentalSettings(blockedKeywords = listOf("gore")), pin = "1234", unlocked = true) { rig, model ->
            model.onEvent(ParentalEvent.StartChangePin)
            runCurrent()
            type(model, "1234")
            type(model, "9999")
            type(model, "9999")
            assertTrue(rig.vault.matches("9999"))
            assertEquals(listOf("gore"), rig.preferences.now.blockedKeywords)
            assertEquals(ParentalStage.Unlocked, model.state.value.stage)
        }

    @Test
    fun `cancelling a PIN change returns to the settings`() =
        pageTest(pin = "1234", unlocked = true) { _, model ->
            model.onEvent(ParentalEvent.StartChangePin)
            runCurrent()
            type(model, "1234")
            model.onEvent(ParentalEvent.CancelPin)
            runCurrent()
            assertEquals(ParentalStage.Unlocked, model.state.value.stage)
        }

    @Test
    fun `disabling asks first, then clears the PIN, the settings and the unlock`() =
        pageTest(initial = ParentalSettings(true, 480, 1320, listOf("gore")), pin = "1234", unlocked = true) { rig, model ->
            model.onEvent(ParentalEvent.AskDisable)
            runCurrent()
            type(model, "1234")
            assertEquals(ParentalPending.Disable, model.state.value.pending)
            model.onEvent(ParentalEvent.DismissPending)
            runCurrent()
            assertEquals(ParentalSettings(true, 480, 1320, listOf("gore")), rig.preferences.now)
            model.onEvent(ParentalEvent.AskDisable)
            runCurrent()
            type(model, "1234")
            model.onEvent(ParentalEvent.ConfirmPending)
            runCurrent()
            assertEquals(ParentalStage.Setup, model.state.value.stage)
            assertEquals(ParentalSettings(), rig.preferences.now)
            assertFalse(rig.guard.hasRecord())
            assertFalse(rig.session.unlocked.value)
        }

    @Test
    fun `resetting a forgotten PIN asks the device and then clears everything`() =
        pageTest(initial = ParentalSettings(blockedKeywords = listOf("gore")), pin = "1234") { rig, model ->
            model.onEvent(ParentalEvent.AskReset)
            model.onEvent(ParentalEvent.ConfirmPending)
            runCurrent()
            assertEquals(listOf(true), rig.auth.prompts)
            assertEquals(ParentalStage.Setup, model.state.value.stage)
            assertEquals(ParentalSettings(), rig.preferences.now)
            assertFalse(rig.guard.hasRecord())
        }

    @Test
    fun `a reset the device does not confirm changes nothing`() =
        pageTest(
            initial = ParentalSettings(blockedKeywords = listOf("gore")),
            pin = "1234",
            auth = FakeDeviceAuth(credentialOk = false),
        ) { rig, model ->
            model.onEvent(ParentalEvent.AskReset)
            model.onEvent(ParentalEvent.ConfirmPending)
            runCurrent()
            assertEquals(ParentalStage.Locked, model.state.value.stage)
            assertEquals(SecurityTexts.RESET_REFUSED, model.state.value.error)
            assertEquals(listOf("gore"), rig.preferences.now.blockedKeywords)
            assertTrue(rig.guard.hasRecord())
        }

    @Test
    fun `change PIN in an unlocked session asks for the current PIN first`() =
        pageTest(pin = "1234", unlocked = true) { rig, model ->
            model.onEvent(ParentalEvent.StartChangePin)
            runCurrent()
            assertEquals(ParentalStage.Locked, model.state.value.stage)
            assertEquals(ParentalVerify.ChangePin, model.state.value.verifying)
            type(model, "0000")
            assertEquals(ParentalStage.Locked, model.state.value.stage)
            type(model, "1234")
            assertEquals(ParentalStage.ChangingPin, model.state.value.stage)
            assertNull(model.state.value.verifying)
            assertTrue(rig.vault.matches("1234"))
        }

    @Test
    fun `disable in an unlocked session asks for the current PIN before the confirmation`() =
        pageTest(pin = "1234", unlocked = true) { rig, model ->
            model.onEvent(ParentalEvent.AskDisable)
            runCurrent()
            assertEquals(ParentalVerify.Disable, model.state.value.verifying)
            assertNull(model.state.value.pending)
            model.onEvent(ParentalEvent.ConfirmPending)
            runCurrent()
            assertTrue(rig.guard.hasRecord())
            type(model, "1234")
            assertEquals(ParentalPending.Disable, model.state.value.pending)
            assertEquals(ParentalStage.Unlocked, model.state.value.stage)
        }

    @Test
    fun `cancelling the PIN check returns to the settings`() =
        pageTest(pin = "1234", unlocked = true) { _, model ->
            model.onEvent(ParentalEvent.AskDisable)
            runCurrent()
            model.onEvent(ParentalEvent.CancelPin)
            runCurrent()
            assertEquals(ParentalStage.Unlocked, model.state.value.stage)
            assertNull(model.state.value.verifying)
        }

    @Test
    fun `two idle minutes lock the settings again`() =
        pageTest(pin = "1234", unlocked = true) { rig, model ->
            advanceTimeBy(1.minutes)
            runCurrent()
            assertEquals(ParentalStage.Unlocked, model.state.value.stage)
            advanceTimeBy(1.minutes + 1.seconds)
            runCurrent()
            assertFalse(rig.session.unlocked.value)
            assertEquals(ParentalStage.Locked, model.state.value.stage)
        }

    @Test
    fun `a touch restarts the idle time`() =
        pageTest(pin = "1234", unlocked = true) { rig, model ->
            advanceTimeBy(1.minutes + 30.seconds)
            model.onEvent(ParentalEvent.AddKeyword("gore"))
            runCurrent()
            advanceTimeBy(1.minutes + 30.seconds)
            runCurrent()
            assertTrue(rig.session.unlocked.value)
            assertEquals(ParentalStage.Unlocked, model.state.value.stage)
        }

    @Test
    fun `a locked session cannot change the settings`() =
        pageTest(pin = "1234", unlocked = true) { rig, model ->
            rig.session.lock()
            runCurrent()
            model.onEvent(ParentalEvent.SetReadingHours(true))
            runCurrent()
            assertFalse(rig.preferences.now.readingHoursEnabled)
        }

    @Test
    fun `leaving the page locks the session`() =
        pageTest(pin = "1234", unlocked = true) { rig, _ ->
            val store = ViewModelStore()
            val factory = viewModelFactory { addInitializer(ParentalControlsViewModel::class) { rig.model() } }
            ViewModelProvider.create(store, factory)[ParentalControlsViewModel::class]
            runCurrent()
            assertTrue(rig.session.unlocked.value)
            store.clear()
            assertFalse(rig.session.unlocked.value)
        }

    @Test
    fun `the app going to the background locks an open page`() =
        pageTest(pin = "1234", unlocked = true) { rig, model ->
            rig.session.lock()
            runCurrent()
            assertEquals(ParentalStage.Locked, model.state.value.stage)
        }
}
