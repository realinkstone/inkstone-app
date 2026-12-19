package moe.boundless.ui.app.settings.pages

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.backup.DriveAutoBackupSettings
import moe.boundless.core.model.backup.DriveBackupEvery
import moe.boundless.feature.backup.drive.DriveAccount
import moe.boundless.feature.backup.drive.DriveBackupEvent
import moe.boundless.feature.backup.drive.DriveBackupUiState
import moe.boundless.feature.backup.drive.DriveFile
import moe.boundless.feature.backup.drive.LocalFilesSummary
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DriveBackupScreenTest {
    private val out = DriveBackupUiState(isLoaded = true)
    private val signedIn = out.copy(account = DriveAccount("me@example.com"), latest = DriveFile(2048, 500))

    private fun ComposeUiTest.tap(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun ComposeUiTest.show(
        state: DriveBackupUiState,
        sent: Sent<DriveBackupEvent>,
    ) = mint { DriveBackupScreen(state, sent.send, { "t$it" }, {}, animate = false) }

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            show(DriveBackupUiState(), Sent())
            onNodeWithTag("drive_screen").assertIsDisplayed()
            onNodeWithTag("drive_sign_in").assertDoesNotExist()
            onNodeWithTag("drive_auto").assertDoesNotExist()
        }

    @Test
    fun `signed out offers sign in and keeps the backup buttons off`() =
        runComposeUiTest {
            val sent = Sent<DriveBackupEvent>()
            show(out, sent)
            onNodeWithTag("drive_back_up").performScrollTo().assertIsNotEnabled()
            onNodeWithTag("drive_restore").performScrollTo().assertIsNotEnabled()
            tap("drive_sign_in")
            assertEquals(listOf<DriveBackupEvent>(DriveBackupEvent.SignIn), sent.all)
        }

    @Test
    fun `sign in is off where google sign in is not supported`() =
        runComposeUiTest {
            show(out.copy(supported = false), Sent())
            onNodeWithTag("drive_sign_in").performScrollTo().assertIsNotEnabled()
        }

    @Test
    fun `signing in shows a spinner in place of the button`() =
        runComposeUiTest {
            show(out.copy(busy = DriveBackupUiState.Busy.SigningIn), Sent())
            onNodeWithTag("drive_sign_in").assertDoesNotExist()
            onNodeWithText("Signing in", ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `signed in shows the account and signs out`() =
        runComposeUiTest {
            val sent = Sent<DriveBackupEvent>()
            show(signedIn, sent)
            onNodeWithText("me@example.com", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("drive_sign_in").assertDoesNotExist()
            tap("drive_sign_out")
            assertEquals(listOf<DriveBackupEvent>(DriveBackupEvent.SignOut), sent.all)
        }

    @Test
    fun `sign out is off while busy`() =
        runComposeUiTest {
            show(signedIn.copy(busy = DriveBackupUiState.Busy.BackingUp), Sent())
            onNodeWithTag("drive_sign_out").performScrollTo().assertIsNotEnabled()
        }

    @Test
    fun `back up sends its event`() =
        runComposeUiTest {
            val sent = Sent<DriveBackupEvent>()
            show(signedIn, sent)
            tap("drive_back_up")
            assertEquals(listOf<DriveBackupEvent>(DriveBackupEvent.BackUp), sent.all)
        }

    @Test
    fun `the last backup shows its time and size`() =
        runComposeUiTest {
            show(signedIn, Sent())
            onNodeWithText("t500", substring = true, ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `no backup yet says none yet`() =
        runComposeUiTest {
            show(signedIn.copy(latest = null), Sent())
            onNodeWithText("None yet", ignoreCase = true).performScrollTo().assertIsDisplayed()
            onNodeWithTag("drive_restore").performScrollTo().assertIsNotEnabled()
        }

    @Test
    fun `restore asks first and then sends`() =
        runComposeUiTest {
            val sent = Sent<DriveBackupEvent>()
            show(signedIn, sent)
            tap("drive_restore")
            assertTrue(sent.all.isEmpty())
            onNodeWithText("Restore from Google Drive?", ignoreCase = true).assertIsDisplayed()
            onNode(hasText("Restore", ignoreCase = true) and !hasTestTag("drive_restore")).performClick()
            assertEquals(listOf<DriveBackupEvent>(DriveBackupEvent.Restore), sent.all)
        }

    @Test
    fun `a cancelled restore sends nothing`() =
        runComposeUiTest {
            val sent = Sent<DriveBackupEvent>()
            show(signedIn, sent)
            tap("drive_restore")
            onNodeWithText("Cancel", ignoreCase = true).performClick()
            assertTrue(sent.all.isEmpty())
            onNodeWithText("Restore from Google Drive?", ignoreCase = true).assertDoesNotExist()
        }

    @Test
    fun `a backup under way shows its progress and no run button`() =
        runComposeUiTest {
            show(signedIn.copy(busy = DriveBackupUiState.Busy.BackingUp, progress = "Sending 2 of 5"), Sent())
            onNodeWithTag("drive_back_up").assertDoesNotExist()
            onNodeWithText("Sending 2 of 5", ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `local files show only where the device can include them`() =
        runComposeUiTest {
            show(signedIn, Sent())
            onNodeWithTag("drive_local_include").assertDoesNotExist()
        }

    @Test
    fun `the local files switch sends and the summaries show`() =
        runComposeUiTest {
            val sent = Sent<DriveBackupEvent>()
            show(signedIn.copy(localAvailable = true, localOnDevice = LocalFilesSummary(3, 2048), localInDrive = null), sent)
            onNodeWithText("3 titles / 2 KB", substring = true, ignoreCase = true).performScrollTo().assertIsDisplayed()
            tap("drive_local_include")
            assertEquals(listOf<DriveBackupEvent>(DriveBackupEvent.SetIncludeLocalFiles(true)), sent.all)
        }

    @Test
    fun `signed out local files ask to sign in`() =
        runComposeUiTest {
            show(out.copy(localAvailable = true), Sent())
            assertTrue(onAllNodesWithText("Sign in to see it", ignoreCase = true).fetchSemanticsNodes().isNotEmpty())
        }

    @Test
    fun `auto backup off hides the interval choices and the switch turns it on`() =
        runComposeUiTest {
            val sent = Sent<DriveBackupEvent>()
            show(signedIn, sent)
            onNodeWithText("30m", ignoreCase = true).assertDoesNotExist()
            tap("drive_auto")
            assertEquals(listOf<DriveBackupEvent>(DriveBackupEvent.SetAutoEnabled(true)), sent.all)
        }

    @Test
    fun `auto backup on shows its caption and sends the interval`() =
        runComposeUiTest {
            val sent = Sent<DriveBackupEvent>()
            show(signedIn.copy(autoBackup = DriveAutoBackupSettings(enabled = true, every = DriveBackupEvery.Day)), sent)
            onNodeWithText("Every day", ignoreCase = true).performScrollTo().assertIsDisplayed()
            onNodeWithText("6h", ignoreCase = true).performScrollTo().performClick()
            onNodeWithText("1w", ignoreCase = true).performScrollTo().performClick()
            assertEquals(
                listOf<DriveBackupEvent>(
                    DriveBackupEvent.SetAutoEvery(DriveBackupEvery.SixHours),
                    DriveBackupEvent.SetAutoEvery(DriveBackupEvery.Week),
                ),
                sent.all,
            )
        }

    @Test
    fun `the auto caption names the last run`() =
        runComposeUiTest {
            show(
                signedIn.copy(autoBackup = DriveAutoBackupSettings(enabled = true, every = DriveBackupEvery.Hour, lastAtEpochMillis = 77)),
                Sent(),
            )
            onNodeWithText("Every hour / last t77", ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `a notice shows and a tap dismisses it`() =
        runComposeUiTest {
            val sent = Sent<DriveBackupEvent>()
            show(signedIn.copy(message = UserMessage(2, "Backed up to Google Drive.")), sent)
            onNodeWithText("Backed up to Google Drive.", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Backed up to Google Drive.", ignoreCase = true).performClick()
            assertTrue(DriveBackupEvent.DismissMessage in sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { DriveBackupScreen(signedIn, {}, { "t$it" }, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
