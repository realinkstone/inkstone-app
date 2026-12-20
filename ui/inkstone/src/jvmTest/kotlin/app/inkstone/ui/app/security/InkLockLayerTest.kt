package app.inkstone.ui.app.security

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import moe.boundless.feature.security.lock.LockEvent
import moe.boundless.feature.security.lock.LockPhase
import moe.boundless.feature.security.lock.LockUiState
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class InkLockLayerTest {
    private val locked =
        LockUiState(resolved = true, isLocked = true, useBiometric = true, biometricAvailable = true, biometricName = "Face ID")

    private class Sent {
        val all = mutableListOf<LockEvent>()
        val send: (LockEvent) -> Unit = { all += it }
    }

    private fun ComposeUiTest.lock(
        state: LockUiState,
        sent: Sent = Sent(),
        dark: Boolean = false,
    ) {
        setContent { Phone { InkLockLayer(state, sent.send, dark = dark, animate = false) } }
    }

    private fun ComposeUiTest.click(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    @Test
    fun `the pin pad sends digits and delete`() =
        runComposeUiTest {
            val sent = Sent()
            lock(locked, sent)
            onNodeWithTag(InkLockTags.SCREEN).assertIsDisplayed()
            click(InkLockTags.key(7))
            click(InkLockTags.key(0))
            click(InkLockTags.BACKSPACE)
            assertEquals(listOf(LockEvent.Digit(7), LockEvent.Digit(0), LockEvent.Backspace), sent.all)
        }

    @Test
    fun `the biometric key and forgot pin send their events`() =
        runComposeUiTest {
            val sent = Sent()
            lock(locked, sent)
            click(InkLockTags.BIOMETRIC)
            click(InkLockTags.FORGOT)
            assertEquals(listOf(LockEvent.RetryBiometric, LockEvent.ForgotPin), sent.all)
        }

    @Test
    fun `no biometric key without biometrics`() =
        runComposeUiTest {
            lock(locked.copy(biometricAvailable = false))
            onNodeWithTag(InkLockTags.BIOMETRIC).assertDoesNotExist()
            onNodeWithTag(InkLockTags.FORGOT).assertExists()
        }

    @Test
    fun `a locked out pad does not answer but biometrics still do`() =
        runComposeUiTest {
            val sent = Sent()
            lock(locked.copy(keypadLocked = true, message = "Too many wrong attempts. Try again in 30 seconds."), sent)
            onNodeWithText("Too many wrong attempts. Try again in 30 seconds.").assertExists()
            click(InkLockTags.key(1))
            click(InkLockTags.BACKSPACE)
            click(InkLockTags.BIOMETRIC)
            assertEquals(listOf<LockEvent>(LockEvent.RetryBiometric), sent.all)
        }

    @Test
    fun `a wrong pin shows its message`() =
        runComposeUiTest {
            lock(locked.copy(message = "Wrong PIN. Try again."))
            onNodeWithText("Wrong PIN. Try again.").assertExists()
        }

    @Test
    fun `nothing answers while the device sheet is up`() =
        runComposeUiTest {
            val sent = Sent()
            lock(locked.copy(authInFlight = true), sent)
            click(InkLockTags.BIOMETRIC)
            click(InkLockTags.FORGOT)
            assertEquals(emptyList(), sent.all)
        }

    @Test
    fun `choosing a new pin shows the pad without biometric or forgot`() =
        runComposeUiTest {
            val sent = Sent()
            var state by mutableStateOf(locked.copy(phase = LockPhase.ChoosingNewPin))
            setContent { Phone { InkLockLayer(state, sent.send, dark = false, animate = false) } }
            for (phase in listOf(LockPhase.ChoosingNewPin, LockPhase.ChoosingNewPinAgain)) {
                state = locked.copy(phase = phase)
                waitForIdle()
                click(InkLockTags.key(4))
                onNodeWithTag(InkLockTags.BIOMETRIC).assertDoesNotExist()
                onNodeWithTag(InkLockTags.FORGOT).assertDoesNotExist()
            }
            assertEquals(listOf<LockEvent>(LockEvent.Digit(4), LockEvent.Digit(4)), sent.all)
        }

    @Test
    fun `a pin that did not carry over asks to set a new one`() =
        runComposeUiTest {
            val sent = Sent()
            lock(locked.copy(phase = LockPhase.NeedsNewPin), sent)
            onNodeWithTag(InkLockTags.key(1)).assertDoesNotExist()
            click(InkLockTags.SET_NEW_PIN)
            click(InkLockTags.BIOMETRIC)
            assertEquals(listOf(LockEvent.ForgotPin, LockEvent.RetryBiometric), sent.all)
        }

    @Test
    fun `no record asks to reset and confirming offers cancel and reset`() =
        runComposeUiTest {
            val sent = Sent()
            lock(locked.copy(phase = LockPhase.NoRecord), sent)
            click(InkLockTags.RESET)
            assertEquals(listOf<LockEvent>(LockEvent.AskReset), sent.all)
        }

    @Test
    fun `confirming a reset offers cancel and reset`() =
        runComposeUiTest {
            val sent = Sent()
            lock(locked.copy(phase = LockPhase.ConfirmingReset), sent)
            click(InkLockTags.CANCEL_RESET)
            click(InkLockTags.CONFIRM_RESET)
            assertEquals(listOf(LockEvent.CancelReset, LockEvent.ConfirmReset), sent.all)
        }

    @Test
    fun `every phase draws a screen in light and dark`() =
        runComposeUiTest {
            var state by mutableStateOf(locked)
            var dark by mutableStateOf(false)
            setContent { Phone { InkLockLayer(state, {}, dark = dark, animate = false) } }
            for (night in listOf(false, true)) {
                for (phase in LockPhase.entries) {
                    dark = night
                    state = locked.copy(phase = phase)
                    waitForIdle()
                    onNodeWithTag(InkLockTags.SCREEN).assertIsDisplayed()
                    onNodeWithTag(InkLockTags.HEADLINE).assertExists()
                }
            }
        }

    @Test
    fun `before the settings are read only the mark shows`() =
        runComposeUiTest {
            lock(LockUiState())
            onNodeWithTag(InkLockTags.WAIT).assertIsDisplayed()
            onNodeWithTag(InkLockTags.SCREEN).assertDoesNotExist()
        }

    @Test
    fun `an unlocked app draws nothing`() =
        runComposeUiTest {
            lock(LockUiState(resolved = true))
            onNodeWithTag(InkLockTags.SCREEN).assertDoesNotExist()
            onNodeWithTag(InkLockTags.COVER).assertDoesNotExist()
            onNodeWithTag(InkLockTags.WAIT).assertDoesNotExist()
        }

    @Test
    fun `the switcher cover shows with the app away`() =
        runComposeUiTest {
            lock(LockUiState(resolved = true, coverShown = true))
            onNodeWithTag(InkLockTags.COVER).assertIsDisplayed()
            onNodeWithTag(InkLockTags.SCREEN).assertDoesNotExist()
        }

    @Test
    fun `the cover goes over a locked screen too`() =
        runComposeUiTest {
            lock(locked.copy(coverShown = true))
            onNodeWithTag(InkLockTags.COVER).assertIsDisplayed()
            onNodeWithTag(InkLockTags.SCREEN).assertExists()
        }

    // Pictures of every state, in light and dark, when INK_LOCK_SHOTS names a folder. Nothing is written otherwise.
    @Test
    fun `pictures of every state`() {
        val folder = System.getenv("INK_LOCK_SHOTS")?.let(::File) ?: return
        folder.mkdirs()
        val states =
            listOf(
                "pin" to locked,
                "pin-typing" to locked.copy(dots = 2),
                "pin-wrong" to locked.copy(message = "Wrong PIN. Try again."),
                "pin-lockout" to locked.copy(keypadLocked = true, message = "Too many wrong attempts. Try again in 30 seconds."),
                "pin-no-biometric" to locked.copy(biometricAvailable = false),
                "pin-fingerprint" to locked.copy(biometricName = "Fingerprint"),
                "choose" to locked.copy(phase = LockPhase.ChoosingNewPin, dots = 1),
                "choose-again" to locked.copy(phase = LockPhase.ChoosingNewPinAgain, dots = 3),
                "choose-mismatch" to locked.copy(phase = LockPhase.ChoosingNewPin, message = "PINs didn't match. Try again."),
                "needs-new" to locked.copy(phase = LockPhase.NeedsNewPin),
                "no-record" to locked.copy(phase = LockPhase.NoRecord),
                "confirm-reset" to locked.copy(phase = LockPhase.ConfirmingReset),
                "wait" to LockUiState(),
                "cover" to LockUiState(resolved = true, coverShown = true),
            )
        for (dark in listOf(false, true)) {
            for ((name, state) in states) {
                runComposeUiTest {
                    setContent { Phone { InkLockLayer(state, {}, dark = dark, animate = false) } }
                    waitForIdle()
                    val image = onNodeWithTag(PHONE).captureToImage().toAwtImage()
                    ImageIO.write(image, "png", File(folder, "$name-${if (dark) "dark" else "light"}.png"))
                }
            }
        }
    }

    private companion object {
        const val PHONE = "phone"
    }

    @Composable
    private fun Phone(content: @Composable () -> Unit) {
        Box(Modifier.size(390.dp, 844.dp).testTag(PHONE)) { content() }
    }
}
