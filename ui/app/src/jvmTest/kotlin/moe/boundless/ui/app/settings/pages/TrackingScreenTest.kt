package moe.boundless.ui.app.settings.pages

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.tracking.TrackAutomationSettings
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.feature.tracking.AutomationReport
import moe.boundless.feature.tracking.screen.CredentialsRequest
import moe.boundless.feature.tracking.screen.TrackerRow
import moe.boundless.feature.tracking.screen.TrackerRowStatus
import moe.boundless.feature.tracking.screen.TrackingDestination
import moe.boundless.feature.tracking.screen.TrackingEvent
import moe.boundless.feature.tracking.screen.TrackingUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TrackingScreenTest {
    private val ani = TrackerId.AniList
    private val mal = TrackerId.MyAnimeList

    private fun row(
        tracker: TrackerId,
        status: TrackerRowStatus,
        username: String? = null,
    ) = TrackerRow(tracker, status, username, usesPassword = false)

    private val signedIn =
        TrackingUiState(
            isLoaded = true,
            signedIn = true,
            rows = listOf(row(ani, TrackerRowStatus.Disconnected), row(mal, TrackerRowStatus.Disconnected)),
        )
    private val connected =
        signedIn.copy(
            rows = listOf(row(ani, TrackerRowStatus.Connected, "bob"), row(mal, TrackerRowStatus.Disconnected)),
        )

    private fun ComposeUiTest.tap(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun ComposeUiTest.inRow(
        tracker: TrackerId,
        text: String,
    ): SemanticsNodeInteraction =
        onNode(hasText(text, ignoreCase = true) and hasAnyAncestor(hasTestTag("tracking_row_${tracker.storedName}")))

    private fun ComposeUiTest.show(
        state: TrackingUiState,
        sent: Sent<TrackingEvent>,
        openUrl: (String) -> Unit = {},
        openAccount: () -> Unit = {},
        openLibrary: (TrackerId) -> Unit = {},
    ) = mint { TrackingScreen(state, sent.send, openUrl, openAccount, openLibrary, {}, animate = false) }

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            show(TrackingUiState(), Sent())
            onNodeWithTag("tracking_list").assertIsDisplayed()
            onNodeWithTag("tracking_account").assertDoesNotExist()
            onNodeWithTag("tracking_row_${ani.storedName}").assertDoesNotExist()
        }

    @Test
    fun `signed out of the account asks to go to account sync`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            show(TrackingUiState(isLoaded = true, signedIn = false), sent)
            onNodeWithText("Sign in to track", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("tracking_row_${ani.storedName}").assertDoesNotExist()
            tap("tracking_account")
            assertEquals(listOf<TrackingEvent>(TrackingEvent.OpenAccount), sent.all)
        }

    @Test
    fun `a failed load offers a retry`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            show(signedIn.copy(loadFailed = true), sent)
            onNodeWithText("Your tracker connections could not be loaded.", ignoreCase = true).assertIsDisplayed()
            tap("tracking_retry")
            assertEquals(listOf<TrackingEvent>(TrackingEvent.Retry), sent.all)
        }

    @Test
    fun `a disconnected tracker signs in`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            show(signedIn, sent)
            inRow(mal, "Sign in").performScrollTo().performClick()
            assertEquals(listOf<TrackingEvent>(TrackingEvent.Connect(mal)), sent.all)
        }

    @Test
    fun `a connecting tracker can be cancelled`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            show(signedIn.copy(rows = listOf(row(ani, TrackerRowStatus.Connecting))), sent)
            onNodeWithText("Connecting...", ignoreCase = true).assertIsDisplayed()
            inRow(ani, "Cancel").performClick()
            assertEquals(listOf<TrackingEvent>(TrackingEvent.CancelConnecting), sent.all)
        }

    @Test
    fun `a tracker that needs reconnecting offers reconnect and sign out`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            show(signedIn.copy(rows = listOf(row(ani, TrackerRowStatus.NeedsReconnect))), sent)
            onNodeWithText("Reconnect needed", ignoreCase = true).assertIsDisplayed()
            inRow(ani, "Reconnect").performClick()
            inRow(ani, "Sign out").performClick()
            assertEquals(listOf(TrackingEvent.Connect(ani), TrackingEvent.AskDisconnect(ani)), sent.all)
        }

    @Test
    fun `a connected tracker names the account and asks before signing out`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            show(connected, sent)
            onNodeWithText("Connected as bob", ignoreCase = true).assertIsDisplayed()
            inRow(ani, "Sign out").performScrollTo().performClick()
            assertEquals(listOf<TrackingEvent>(TrackingEvent.AskDisconnect(ani)), sent.all)
        }

    @Test
    fun `a pending sign out confirms and cancels`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            show(connected.copy(pendingDisconnect = ani), sent)
            onNodeWithText("Sign out of AniList?", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("tracking_confirm_sign_out").performClick()
            onNodeWithText("Cancel", ignoreCase = true).performClick()
            assertEquals(listOf(TrackingEvent.ConfirmDisconnect, TrackingEvent.DismissDisconnect), sent.all)
        }

    @Test
    fun `options and automation show only for a connected tracker`() =
        runComposeUiTest {
            show(signedIn, Sent())
            onNodeWithTag("tracking_auto_link_${ani.storedName}").assertDoesNotExist()
            onNodeWithTag("tracking_check_now").assertDoesNotExist()
        }

    @Test
    fun `the auto switches and library row send their events`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            show(connected, sent)
            tap("tracking_auto_link_${ani.storedName}")
            tap("tracking_auto_status_${ani.storedName}")
            tap("tracking_library_${ani.storedName}")
            assertEquals(
                listOf(TrackingEvent.SetAutoLink(ani, true), TrackingEvent.SetAutoStatus(ani, true), TrackingEvent.OpenLibrary(ani)),
                sent.all,
            )
        }

    @Test
    fun `an auto switch that is on sends off`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            show(connected.copy(automation = TrackAutomationSettings(autoLink = setOf(ani))), sent)
            tap("tracking_auto_link_${ani.storedName}")
            assertEquals(listOf<TrackingEvent>(TrackingEvent.SetAutoLink(ani, false)), sent.all)
        }

    @Test
    fun `drop after sends the days picked`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            show(connected, sent)
            onNodeWithText("60 days", ignoreCase = true).performScrollTo().performClick()
            onNodeWithText("Never", ignoreCase = true).performScrollTo().performClick()
            assertEquals(listOf<TrackingEvent>(TrackingEvent.SetDropAfter(60), TrackingEvent.SetDropAfter(0)), sent.all)
        }

    @Test
    fun `check now runs the automation once and not while running`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            show(connected, sent)
            tap("tracking_check_now")
            assertEquals(listOf<TrackingEvent>(TrackingEvent.RunAutomation), sent.all)
        }

    @Test
    fun `a running check sends nothing and says checking`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            show(connected.copy(automationRunning = true), sent)
            onNodeWithText("Checking...", ignoreCase = true).performScrollTo().assertIsDisplayed()
            tap("tracking_check_now")
            assertTrue(sent.all.isEmpty())
        }

    @Test
    fun `the last check is worded`() =
        runComposeUiTest {
            show(connected.copy(automationReport = AutomationReport(linked = 3, statusChanged = 2, unmatched = 1)), Sent())
            onNodeWithText(
                "Last check: 3 linked, 2 statuses updated, 1",
                substring = true,
                ignoreCase = true,
            ).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `the credentials sheet needs both fields and sends them as typed`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            show(signedIn.copy(credentials = CredentialsRequest(TrackerId.Kitsu)), sent)
            onNodeWithText("Sign in to Kitsu", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("tracking_credentials_submit").assertIsNotEnabled()
            onNodeWithTag("tracking_credentials_identifier").performTextInput("me@example.com")
            onNodeWithTag("tracking_credentials_submit").assertIsNotEnabled()
            onNodeWithTag("tracking_credentials_password").performTextInput("hunter2")
            onNodeWithTag("tracking_credentials_submit").performClick()
            assertEquals(listOf<TrackingEvent>(TrackingEvent.SubmitCredentials("me@example.com", "hunter2")), sent.all)
        }

    @Test
    fun `a busy credentials sheet has no submit and shows the error`() =
        runComposeUiTest {
            show(signedIn.copy(credentials = CredentialsRequest(TrackerId.Kitsu, busy = true, error = "Wrong password")), Sent())
            onNodeWithTag("tracking_credentials_submit").assertDoesNotExist()
            onNodeWithText("Wrong password", ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `cancelling the credentials sheet dismisses it`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            show(signedIn.copy(credentials = CredentialsRequest(TrackerId.Kitsu)), sent)
            onNodeWithText("Cancel", ignoreCase = true).performClick()
            assertEquals(listOf<TrackingEvent>(TrackingEvent.DismissCredentials), sent.all)
        }

    @Test
    fun `a browser request opens the address and is handled`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            val opened = mutableListOf<String>()
            show(signedIn.copy(navRequest = NavRequest(5, TrackingDestination.OpenBrowser("https://anilist.co/auth"))), sent, openUrl = {
                opened +=
                    it
            })
            waitForIdle()
            assertEquals(listOf("https://anilist.co/auth"), opened)
            assertEquals(listOf<TrackingEvent>(TrackingEvent.NavHandled(5)), sent.all)
        }

    @Test
    fun `an account request goes to account sync and a library request to that tracker`() =
        runComposeUiTest {
            var accounts = 0
            show(signedIn.copy(navRequest = NavRequest(1, TrackingDestination.OpenAccount)), Sent(), openAccount = { accounts++ })
            waitForIdle()
            assertEquals(1, accounts)
        }

    @Test
    fun `a library request opens that tracker library`() =
        runComposeUiTest {
            val libraries = mutableListOf<TrackerId>()
            show(signedIn.copy(navRequest = NavRequest(2, TrackingDestination.OpenLibrary(mal))), Sent(), openLibrary = { libraries += it })
            waitForIdle()
            assertEquals(listOf(mal), libraries)
        }

    @Test
    fun `a notice shows and a tap reports it shown`() =
        runComposeUiTest {
            val sent = Sent<TrackingEvent>()
            show(signedIn.copy(message = UserMessage(8, "Signed in to AniList")), sent)
            onNodeWithText("Signed in to AniList", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Signed in to AniList", ignoreCase = true).performClick()
            assertTrue(TrackingEvent.MessageShown(8) in sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { TrackingScreen(signedIn, {}, {}, {}, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
