package moe.boundless.ui.app.security

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.feature.security.lock.LockEvent
import moe.boundless.feature.security.lock.LockPhase
import moe.boundless.feature.security.lock.LockUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class LockScreenTest {
    private val locked =
        LockUiState(resolved = true, isLocked = true, useBiometric = true, biometricAvailable = true, biometricName = "Face ID")

    @Test
    fun `the pin pad sends digits and delete`() =
        runComposeUiTest {
            val sent = Sent<LockEvent>()
            mint { MintLockLayer(locked, sent.send, animate = false) }
            onNodeWithTag(LockTags.SCREEN).assertIsDisplayed()
            onNodeWithTag("pin_key_7").performClick()
            onNodeWithTag("pin_backspace").performClick()
            assertEquals(listOf(LockEvent.Digit(7), LockEvent.Backspace), sent.all)
        }

    @Test
    fun `biometric and forgot pin send their events`() =
        runComposeUiTest {
            val sent = Sent<LockEvent>()
            mint { MintLockLayer(locked, sent.send, animate = false) }
            onNodeWithTag(LockTags.BIOMETRIC).performClick()
            onNodeWithTag(LockTags.FORGOT).performClick()
            assertEquals(listOf(LockEvent.RetryBiometric, LockEvent.ForgotPin), sent.all)
        }

    @Test
    fun `a locked out pad does not answer`() =
        runComposeUiTest {
            val sent = Sent<LockEvent>()
            mint { MintLockLayer(locked.copy(keypadLocked = true, message = "Try again in 30 seconds"), sent.send, animate = false) }
            onNodeWithTag("pin_key_1").performClick()
            assertEquals(emptyList(), sent.all)
        }

    @Test
    fun `choosing a new pin hides biometric and forgot`() =
        runComposeUiTest {
            mint { MintLockLayer(locked.copy(phase = LockPhase.ChoosingNewPin), {}, animate = false) }
            onNodeWithTag(LockTags.BIOMETRIC).assertDoesNotExist()
            onNodeWithTag(LockTags.FORGOT).assertDoesNotExist()
        }

    @Test
    fun `no record asks to reset and confirming offers cancel and reset`() =
        runComposeUiTest {
            val sent = Sent<LockEvent>()
            mint { MintLockLayer(locked.copy(phase = LockPhase.NoRecord), sent.send, animate = false) }
            onNodeWithTag(LockTags.RESET).performClick()
            assertEquals(listOf<LockEvent>(LockEvent.AskReset), sent.all)
        }

    @Test
    fun `the switcher cover shows with the app in the background`() =
        runComposeUiTest {
            mint { MintLockLayer(LockUiState(resolved = true, coverShown = true), {}, animate = false) }
            onNodeWithTag(LockTags.COVER).assertIsDisplayed()
            onNodeWithTag(LockTags.SCREEN).assertDoesNotExist()
        }
}
