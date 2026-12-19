package moe.boundless.ui.app.settings.pages

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.security.AppLockSettings
import moe.boundless.feature.security.applock.AppLockEvent
import moe.boundless.feature.security.applock.AppLockStage
import moe.boundless.feature.security.applock.AppLockUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AppLockScreenTest {
    private val on =
        AppLockUiState(isLoaded = true, isEnabled = true, biometricAvailable = true, biometricName = "Face ID", graceMinutes = 5)

    private fun ComposeUiTest.tap(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            mint { AppLockScreen(AppLockUiState(), {}, {}, animate = false) }
            onNodeWithTag("applock_list").assertIsDisplayed()
            onNodeWithTag("applock_enabled").assertDoesNotExist()
            onNodeWithTag("applock_hide_switcher").assertDoesNotExist()
        }

    @Test
    fun `the lock off hides its options and the switch turns it on`() =
        runComposeUiTest {
            val sent = Sent<AppLockEvent>()
            mint { AppLockScreen(AppLockUiState(isLoaded = true), sent.send, {}, animate = false) }
            onNodeWithTag("applock_change_pin").assertDoesNotExist()
            onNodeWithTag("applock_biometric").assertDoesNotExist()
            onNodeWithTag("applock_grace").assertDoesNotExist()
            tap("applock_enabled")
            assertEquals(listOf<AppLockEvent>(AppLockEvent.SetEnabled(true)), sent.all)
        }

    @Test
    fun `the lock on turns off and shows its options`() =
        runComposeUiTest {
            val sent = Sent<AppLockEvent>()
            mint { AppLockScreen(on, sent.send, {}, animate = false) }
            onNodeWithTag("applock_change_pin").assertExists()
            onNodeWithTag("applock_grace").assertExists()
            tap("applock_enabled")
            assertEquals(listOf<AppLockEvent>(AppLockEvent.SetEnabled(false)), sent.all)
        }

    @Test
    fun `biometrics and change pin and hide switcher send their events`() =
        runComposeUiTest {
            val sent = Sent<AppLockEvent>()
            mint { AppLockScreen(on, sent.send, {}, animate = false) }
            tap("applock_biometric")
            tap("applock_change_pin")
            tap("applock_hide_switcher")
            assertEquals(
                listOf(AppLockEvent.SetUseBiometric(false), AppLockEvent.StartChangePin, AppLockEvent.SetHideInAppSwitcher(true)),
                sent.all,
            )
        }

    @Test
    fun `no biometric row where the device has none`() =
        runComposeUiTest {
            mint { AppLockScreen(on.copy(biometricAvailable = false), {}, {}, animate = false) }
            onNodeWithTag("applock_biometric").assertDoesNotExist()
        }

    @Test
    fun `picking a grace sends the minutes`() =
        runComposeUiTest {
            val sent = Sent<AppLockEvent>()
            mint { AppLockScreen(on, sent.send, {}, animate = false) }
            tap("applock_grace_15")
            tap("applock_grace_${AppLockSettings.GRACE_ALWAYS}")
            tap("applock_grace_${AppLockSettings.GRACE_NEVER}")
            assertEquals(
                listOf<AppLockEvent>(
                    AppLockEvent.SetGrace(15),
                    AppLockEvent.SetGrace(AppLockSettings.GRACE_ALWAYS),
                    AppLockEvent.SetGrace(AppLockSettings.GRACE_NEVER),
                ),
                sent.all,
            )
        }

    @Test
    fun `the grace note follows the choice`() =
        runComposeUiTest {
            mint { AppLockScreen(on.copy(graceMinutes = 1), {}, {}, animate = false) }
            onNodeWithText("within 1 minute", substring = true, ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `the always note names every return`() =
        runComposeUiTest {
            mint { AppLockScreen(on.copy(graceMinutes = AppLockSettings.GRACE_ALWAYS), {}, {}, animate = false) }
            onNodeWithText("Every return from the background", substring = true, ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `choosing a pin takes the page and its keys send digits`() =
        runComposeUiTest {
            val sent = Sent<AppLockEvent>()
            mint { AppLockScreen(on.copy(stage = AppLockStage.CreatingPin, dots = 2), sent.send, {}, animate = false) }
            onNodeWithTag("applock_pin_choice").assertIsDisplayed()
            onNodeWithTag("applock_enabled").assertDoesNotExist()
            onNodeWithText("Create App Lock PIN", ignoreCase = true).assertIsDisplayed()
            tap("pin_key_7")
            tap("pin_key_0")
            tap("pin_backspace")
            tap("applock_cancel")
            assertEquals(
                listOf(AppLockEvent.Digit(7), AppLockEvent.Digit(0), AppLockEvent.Backspace, AppLockEvent.CancelPin),
                sent.all,
            )
        }

    @Test
    fun `the pin title follows confirming and changing and shows the error`() =
        runComposeUiTest {
            mint {
                AppLockScreen(
                    on.copy(stage = AppLockStage.ChangingPin, confirming = true, error = "PINs do not match"),
                    {},
                    {},
                    animate = false,
                )
            }
            onNodeWithText("Confirm your PIN", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("PINs do not match", ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `changing a pin names the change`() =
        runComposeUiTest {
            mint { AppLockScreen(on.copy(stage = AppLockStage.ChangingPin), {}, {}, animate = false) }
            onNodeWithTag("applock_pin_choice").assertIsDisplayed()
            onNodeWithText("Change PIN", ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { AppLockScreen(on, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
