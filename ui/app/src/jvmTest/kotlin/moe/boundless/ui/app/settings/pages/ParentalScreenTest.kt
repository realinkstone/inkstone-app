package moe.boundless.ui.app.settings.pages

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.feature.security.parental.ParentalEvent
import moe.boundless.feature.security.parental.ParentalPending
import moe.boundless.feature.security.parental.ParentalStage
import moe.boundless.feature.security.parental.ParentalUiState
import moe.boundless.feature.security.parental.ParentalVerify
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ParentalScreenTest {
    private val unlocked =
        ParentalUiState(isLoaded = true, stage = ParentalStage.Unlocked, readingHoursEnabled = true, keywords = listOf("gore"))

    private fun ComposeUiTest.tap(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    @Test
    fun `a page still loading shows no stage`() =
        runComposeUiTest {
            mint { ParentalScreen(ParentalUiState(), {}, {}, animate = false) }
            onNodeWithTag("parental_setup").assertDoesNotExist()
            onNodeWithTag("parental_locked").assertDoesNotExist()
            onNodeWithTag("parental_hours").assertDoesNotExist()
        }

    @Test
    fun `set up starts the setup`() =
        runComposeUiTest {
            val sent = Sent<ParentalEvent>()
            mint { ParentalScreen(ParentalUiState(isLoaded = true), sent.send, {}, animate = false) }
            onNodeWithTag("parental_setup").assertIsDisplayed()
            tap("parental_setup_action")
            assertEquals(listOf<ParentalEvent>(ParentalEvent.StartSetup), sent.all)
        }

    @Test
    fun `the locked page takes digits and backspace and offers a reset`() =
        runComposeUiTest {
            val sent = Sent<ParentalEvent>()
            mint {
                ParentalScreen(
                    ParentalUiState(isLoaded = true, stage = ParentalStage.Locked, dots = 1),
                    sent.send,
                    {},
                    animate = false,
                )
            }
            onNodeWithText("Enter parental PIN", ignoreCase = true).assertIsDisplayed()
            tap("pin_key_4")
            tap("pin_key_2")
            tap("pin_backspace")
            tap("parental_reset")
            assertEquals(
                listOf(ParentalEvent.Digit(4), ParentalEvent.Digit(2), ParentalEvent.Backspace, ParentalEvent.AskReset),
                sent.all,
            )
        }

    @Test
    fun `a locked keypad answers nothing and shows the error`() =
        runComposeUiTest {
            val sent = Sent<ParentalEvent>()
            val state = ParentalUiState(isLoaded = true, stage = ParentalStage.Locked, keypadLocked = true, error = "Too many tries")
            mint { ParentalScreen(state, sent.send, {}, animate = false) }
            onNodeWithText("Too many tries", ignoreCase = true).assertIsDisplayed()
            tap("pin_key_1")
            assertTrue(sent.all.isEmpty())
        }

    @Test
    fun `verifying for a change offers cancel in place of reset`() =
        runComposeUiTest {
            val sent = Sent<ParentalEvent>()
            val state = ParentalUiState(isLoaded = true, stage = ParentalStage.Locked, verifying = ParentalVerify.ChangePin)
            mint { ParentalScreen(state, sent.send, {}, animate = false) }
            onNodeWithTag("parental_reset").assertDoesNotExist()
            tap("parental_cancel")
            assertEquals(listOf<ParentalEvent>(ParentalEvent.CancelPin), sent.all)
        }

    @Test
    fun `choosing a pin names the step and cancels`() =
        runComposeUiTest {
            val sent = Sent<ParentalEvent>()
            mint { ParentalScreen(ParentalUiState(isLoaded = true, stage = ParentalStage.CreatingPin), sent.send, {}, animate = false) }
            onNodeWithText("Create parental PIN", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Enter a 4-digit PIN", ignoreCase = true).assertIsDisplayed()
            tap("pin_key_9")
            tap("parental_cancel")
            assertEquals(listOf(ParentalEvent.Digit(9), ParentalEvent.CancelPin), sent.all)
        }

    @Test
    fun `confirming a changed pin asks to confirm`() =
        runComposeUiTest {
            val state = ParentalUiState(isLoaded = true, stage = ParentalStage.ChangingPin, confirming = true)
            mint { ParentalScreen(state, {}, {}, animate = false) }
            onNodeWithText("Change parental PIN", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Confirm your PIN", ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `the hours switch sends and the times show only while on`() =
        runComposeUiTest {
            val sent = Sent<ParentalEvent>()
            mint { ParentalScreen(unlocked.copy(readingHoursEnabled = false), sent.send, {}, animate = false) }
            onNodeWithTag("parental_start_hour_more").assertDoesNotExist()
            tap("parental_hours")
            assertEquals(listOf<ParentalEvent>(ParentalEvent.SetReadingHours(true)), sent.all)
        }

    @Test
    fun `the time rows move the window`() =
        runComposeUiTest {
            val sent = Sent<ParentalEvent>()
            mint { ParentalScreen(unlocked, sent.send, {}, animate = false) }
            tap("parental_start_hour_more")
            tap("parental_start_hour_less")
            tap("parental_end_min_more")
            tap("parental_end_min_less")
            assertEquals(
                listOf(ParentalEvent.SetStart(540), ParentalEvent.SetStart(420), ParentalEvent.SetEnd(1325), ParentalEvent.SetEnd(1375)),
                sent.all,
            )
        }

    @Test
    fun `a keyword is added from the field and the field clears`() =
        runComposeUiTest {
            val sent = Sent<ParentalEvent>()
            mint { ParentalScreen(unlocked, sent.send, {}, animate = false) }
            onNodeWithTag("parental_keyword_add").performScrollTo().assertIsNotEnabled()
            onNodeWithTag("parental_keyword_field").performScrollTo().performTextInput("horror")
            tap("parental_keyword_add")
            assertEquals(listOf<ParentalEvent>(ParentalEvent.AddKeyword("horror")), sent.all)
            onNodeWithTag("parental_keyword_add").assertIsNotEnabled()
        }

    @Test
    fun `a listed keyword shows and removes`() =
        runComposeUiTest {
            val sent = Sent<ParentalEvent>()
            mint { ParentalScreen(unlocked, sent.send, {}, animate = false) }
            onNodeWithText("Gore", ignoreCase = true).performScrollTo().assertIsDisplayed()
            tap("parental_remove_gore")
            assertEquals(listOf<ParentalEvent>(ParentalEvent.RemoveKeyword("gore")), sent.all)
        }

    @Test
    fun `change pin and disable ask first`() =
        runComposeUiTest {
            val sent = Sent<ParentalEvent>()
            mint { ParentalScreen(unlocked, sent.send, {}, animate = false) }
            tap("parental_change_pin")
            tap("parental_disable")
            assertEquals(listOf(ParentalEvent.StartChangePin, ParentalEvent.AskDisable), sent.all)
        }

    @Test
    fun `a pending disable asks and confirms`() =
        runComposeUiTest {
            val sent = Sent<ParentalEvent>()
            mint { ParentalScreen(unlocked.copy(pending = ParentalPending.Disable), sent.send, {}, animate = false) }
            onNodeWithText("Disable parental controls?", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("parental_confirm").performClick()
            assertEquals(listOf<ParentalEvent>(ParentalEvent.ConfirmPending), sent.all)
        }

    @Test
    fun `a pending reset can be dismissed`() =
        runComposeUiTest {
            val sent = Sent<ParentalEvent>()
            val state = ParentalUiState(isLoaded = true, stage = ParentalStage.Locked, pending = ParentalPending.Reset)
            mint { ParentalScreen(state, sent.send, {}, animate = false) }
            onNodeWithText("Reset parental controls?", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Cancel", ignoreCase = true).performClick()
            assertEquals(listOf<ParentalEvent>(ParentalEvent.DismissPending), sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { ParentalScreen(unlocked, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
