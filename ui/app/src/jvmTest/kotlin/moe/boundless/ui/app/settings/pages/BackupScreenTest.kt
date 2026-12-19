package moe.boundless.ui.app.settings.pages

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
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
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.core.model.backup.BackupScheduleSettings
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.RestoreSummary
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.backup.SectionResult
import moe.boundless.feature.backup.screen.BackupEvent
import moe.boundless.feature.backup.screen.BackupFlow
import moe.boundless.feature.backup.screen.BackupRequest
import moe.boundless.feature.backup.screen.BackupUiState
import moe.boundless.feature.backup.screen.ExportGroupRow
import moe.boundless.feature.backup.screen.RestoreAvailability
import moe.boundless.feature.backup.screen.RestoreRow
import moe.boundless.feature.backup.screen.RunPhase
import moe.boundless.feature.backup.screen.RunRow
import moe.boundless.feature.backup.screen.SnapshotRow
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class BackupScreenTest {
    private val loaded =
        BackupUiState(
            isLoaded = true,
            schedule = BackupScheduleSettings(enabled = false, intervalHours = 24, keepCount = 5, safetySnapshot = true),
            intervalChoices = listOf(6, 24, 168),
            keepChoices = listOf(3, 5, 0),
            snapshotsLoaded = true,
        )
    private val auto = loaded.copy(schedule = loaded.schedule.copy(enabled = true))

    private fun ComposeUiTest.tap(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun ComposeUiTest.show(
        state: BackupUiState,
        sent: Sent<BackupEvent>,
        onPick: () -> Unit = {},
        onShare: (String, String) -> Unit = { _, _ -> },
    ) = mint { BackupScreen(state, sent.send, { "t$it" }, onPick, onShare, {}, animate = false) }

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            show(BackupUiState(), Sent())
            onNodeWithTag("backup_list").assertIsDisplayed()
            onNodeWithTag("backup_export").assertDoesNotExist()
            onNodeWithTag("backup_auto").assertDoesNotExist()
        }

    @Test
    fun `export and back up now send their events and import opens the picker`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            var picks = 0
            show(loaded, sent, onPick = { picks++ })
            tap("backup_export")
            tap("backup_import")
            tap("backup_now")
            assertEquals(1, picks)
            assertEquals(listOf(BackupEvent.StartExport, BackupEvent.BackUpNow), sent.all)
        }

    @Test
    fun `auto backup off hides its choices and the switch turns it on`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded, sent)
            onNodeWithText("Back up every", ignoreCase = true).assertDoesNotExist()
            tap("backup_auto")
            assertEquals(listOf<BackupEvent>(BackupEvent.SetAutoBackup(true)), sent.all)
        }

    @Test
    fun `auto backup on shows the interval and keep choices and sends the pick`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(auto, sent)
            onNodeWithText("At least every 24 hours", ignoreCase = true).performScrollTo().assertIsDisplayed()
            onNodeWithText("6 h", ignoreCase = true).performScrollTo().performClick()
            onNodeWithText("All", ignoreCase = true).performScrollTo().performClick()
            onNodeWithText("3", ignoreCase = true).performScrollTo().performClick()
            assertEquals(listOf(BackupEvent.SetInterval(6), BackupEvent.SetKeep(0), BackupEvent.SetKeep(3)), sent.all)
        }

    @Test
    fun `the safety snapshot switch sends its value`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded, sent)
            tap("backup_safety")
            assertEquals(listOf<BackupEvent>(BackupEvent.SetSafetySnapshot(false)), sent.all)
        }

    @Test
    fun `the last backup shows only when there is one or auto is on`() =
        runComposeUiTest {
            show(loaded, Sent())
            onNodeWithText("Last backup", ignoreCase = true).assertDoesNotExist()
        }

    @Test
    fun `a past backup shows its time`() =
        runComposeUiTest {
            show(loaded.copy(schedule = loaded.schedule.copy(lastAtEpochMillis = 1234)), Sent())
            onNodeWithText("t1234", ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `auto on and never run says never`() =
        runComposeUiTest {
            show(auto, Sent())
            onNodeWithText("Never", ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `no snapshots says so and while reading says counting`() =
        runComposeUiTest {
            show(loaded, Sent())
            onNodeWithText("No snapshots yet", ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `snapshots still being read say counting`() =
        runComposeUiTest {
            show(loaded.copy(snapshotsLoaded = false), Sent())
            onNodeWithText("Counting what is in the file", ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `a snapshot restores from its row`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded.copy(snapshots = listOf(SnapshotRow("a.bndl", 2048, 99))), sent)
            onNodeWithText("t99", ignoreCase = true).performScrollTo().assertIsDisplayed()
            onNode(
                hasText("Restore", ignoreCase = true) and hasAnyAncestor(hasTestTag("backup_snapshot_a.bndl")),
            ).performScrollTo().performClick()
            assertEquals(listOf<BackupEvent>(BackupEvent.RestoreSnapshot("a.bndl")), sent.all)
        }

    @Test
    fun `a snapshot deletes only after a confirmation`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded.copy(snapshots = listOf(SnapshotRow("a.bndl", 2048, 99))), sent)
            onNode(
                hasText("Delete", ignoreCase = true) and hasAnyAncestor(hasTestTag("backup_snapshot_a.bndl")),
            ).performScrollTo().performClick()
            assertTrue(sent.all.isEmpty())
            onNodeWithText("Delete this snapshot?", ignoreCase = true).assertIsDisplayed()
            onNode(hasText("Delete", ignoreCase = true) and !hasAnyAncestor(hasTestTag("backup_snapshot_a.bndl"))).performClick()
            assertEquals(listOf<BackupEvent>(BackupEvent.DeleteSnapshot("a.bndl")), sent.all)
        }

    @Test
    fun `a cancelled delete sends nothing`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded.copy(snapshots = listOf(SnapshotRow("a.bndl", 2048, 99))), sent)
            onNode(
                hasText("Delete", ignoreCase = true) and hasAnyAncestor(hasTestTag("backup_snapshot_a.bndl")),
            ).performScrollTo().performClick()
            onNodeWithText("Cancel", ignoreCase = true).performClick()
            assertTrue(sent.all.isEmpty())
            onNodeWithText("Delete this snapshot?", ignoreCase = true).assertDoesNotExist()
        }

    @Test
    fun `a file to share is offered once and reported handled`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            val shared = mutableListOf<Pair<String, String>>()
            show(loaded.copy(request = BackupRequest.ShareFile(4, "/tmp/x.bndl", "x.bndl")), sent, onShare = { p, n -> shared += p to n })
            waitForIdle()
            assertEquals(listOf("/tmp/x.bndl" to "x.bndl"), shared)
            assertEquals(listOf<BackupEvent>(BackupEvent.RequestHandled(4)), sent.all)
        }

    @Test
    fun `a notice shows and a tap reports it shown`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded.copy(message = UserMessage(3, "Backup written")), sent)
            onNodeWithText("Backup written", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Backup written", ignoreCase = true).performClick()
            assertTrue(BackupEvent.MessageShown(3) in sent.all)
        }

    private val groups =
        listOf(
            ExportGroupRow(BackupSectionId.LibraryAndCategories, "Library", selected = true, unavailable = false),
            ExportGroupRow(BackupSectionId.History, "History", selected = false, unavailable = false),
            ExportGroupRow(BackupSectionId.Downloads, "Downloads", selected = false, unavailable = true),
        )

    @Test
    fun `the export sheet toggles a group and continues`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded.copy(flow = BackupFlow.ChoosingExport(groups)), sent)
            onNodeWithTag("backup_export_group_History").performClick()
            onNodeWithTag("backup_export_continue").performClick()
            assertEquals(listOf(BackupEvent.ToggleExportGroup(BackupSectionId.History), BackupEvent.ContinueExport), sent.all)
        }

    @Test
    fun `everything selects every group on offer`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded.copy(flow = BackupFlow.ChoosingExport(groups)), sent)
            onNodeWithText("Everything", ignoreCase = true).performClick()
            assertEquals(listOf<BackupEvent>(BackupEvent.SetExportAll(true)), sent.all)
        }

    @Test
    fun `an unavailable group says so and sends nothing`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded.copy(flow = BackupFlow.ChoosingExport(groups)), sent)
            onNodeWithText("Not available yet", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("backup_export_group_Downloads").performClick()
            assertTrue(sent.all.isEmpty())
        }

    @Test
    fun `continue is off with no group chosen`() =
        runComposeUiTest {
            show(loaded.copy(flow = BackupFlow.ChoosingExport(groups.map { it.copy(selected = false) })), Sent())
            onNodeWithTag("backup_export_continue").assertIsNotEnabled()
        }

    @Test
    fun `cancelling the export sheet sends cancel`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded.copy(flow = BackupFlow.ChoosingExport(groups)), sent)
            onNodeWithText("Cancel", ignoreCase = true).performClick()
            assertEquals(listOf<BackupEvent>(BackupEvent.Cancel), sent.all)
        }

    @Test
    fun `the export password may be empty`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded.copy(flow = BackupFlow.AskingExportPassword), sent)
            onNodeWithTag("backup_password_confirm").performClick()
            assertEquals(listOf<BackupEvent>(BackupEvent.ConfirmExport("")), sent.all)
        }

    @Test
    fun `the export password is sent as typed`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded.copy(flow = BackupFlow.AskingExportPassword), sent)
            onNodeWithTag("backup_password_field").performTextInput("s3cret")
            onNodeWithTag("backup_password_confirm").performClick()
            assertEquals(listOf<BackupEvent>(BackupEvent.ConfirmExport("s3cret")), sent.all)
        }

    @Test
    fun `unlocking needs a password and a wrong one shows the error`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded.copy(flow = BackupFlow.AskingPassword(wrong = true, unlocking = false)), sent)
            onNodeWithText("Wrong password, or this backup file is corrupted.", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("backup_password_confirm").assertIsNotEnabled()
            onNodeWithTag("backup_password_field").performTextInput("pw")
            onNodeWithTag("backup_password_confirm").performClick()
            assertEquals(listOf<BackupEvent>(BackupEvent.PasswordEntered("pw")), sent.all)
        }

    private fun restoring(
        selected: Boolean = true,
        origin: BackupOrigin = BackupOrigin.Boundless,
    ) = BackupFlow.ChoosingRestore(
        origin = origin,
        exportedAtEpochMillis = 55,
        rows =
            listOf(
                RestoreRow(
                    BackupSectionId.LibraryAndCategories,
                    "Library",
                    RestoreAvailability.Available,
                    selected,
                    SectionPreview(toAdd = 4),
                ),
                RestoreRow(BackupSectionId.History, "History", RestoreAvailability.NotInFile, false, null),
            ),
        notes = listOf("From an older version"),
        safetySnapshot = true,
        fetches = 2,
        isReadingPreview = false,
    )

    @Test
    fun `the restore sheet shows what it would add and confirms`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded.copy(flow = restoring()), sent)
            onNodeWithText("Restore backup", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Adds 4 titles", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Not in this file", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Written t55", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("From an older version", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("backup_restore_confirm").performClick()
            assertEquals(listOf<BackupEvent>(BackupEvent.ConfirmRestore), sent.all)
        }

    @Test
    fun `a section toggles and a missing one sends nothing`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded.copy(flow = restoring()), sent)
            onNodeWithTag("backup_restore_group_LibraryAndCategories").performClick()
            onNodeWithTag("backup_restore_group_History").performClick()
            assertEquals(listOf<BackupEvent>(BackupEvent.ToggleRestoreSection(BackupSectionId.LibraryAndCategories)), sent.all)
        }

    @Test
    fun `restore is off with nothing chosen`() =
        runComposeUiTest {
            show(loaded.copy(flow = restoring(selected = false)), Sent())
            onNodeWithTag("backup_restore_confirm").assertIsNotEnabled()
        }

    @Test
    fun `an import from another app names it`() =
        runComposeUiTest {
            show(loaded.copy(flow = restoring(origin = BackupOrigin.Mihon)), Sent())
            onNodeWithText("Import from Mihon", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Import", ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `a failed safety snapshot offers restore anyway`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            show(loaded.copy(flow = BackupFlow.SnapshotFailed("No space left")), sent)
            onNodeWithText("The safety snapshot could not be written", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Restore anyway", ignoreCase = true).performClick()
            assertEquals(listOf<BackupEvent>(BackupEvent.RestoreWithoutSnapshot), sent.all)
        }

    @Test
    fun `a restore under way can be stopped and not twice`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            val rows = listOf(RunRow(BackupSectionId.History, "History", RunPhase.Running, 2, 10, null))
            show(loaded.copy(flow = BackupFlow.Restoring(rows, cancelling = false)), sent)
            onNodeWithTag("backup_stop").performClick()
            assertEquals(listOf<BackupEvent>(BackupEvent.Cancel), sent.all)
        }

    @Test
    fun `a stopping restore turns stop off`() =
        runComposeUiTest {
            val rows = listOf(RunRow(BackupSectionId.History, "History", RunPhase.Running, 2, 10, null))
            show(loaded.copy(flow = BackupFlow.Restoring(rows, cancelling = true)), Sent())
            onNodeWithTag("backup_stop").assertIsNotEnabled()
        }

    @Test
    fun `a finished restore shows its result and done dismisses it`() =
        runComposeUiTest {
            val sent = Sent<BackupEvent>()
            val result = SectionResult.Done(added = 3)
            val rows = listOf(RunRow(BackupSectionId.History, "History", RunPhase.Done, 3, 3, result))
            val summary = RestoreSummary(mapOf(BackupSectionId.History to result))
            show(loaded.copy(flow = BackupFlow.Finished(summary, rows)), sent)
            onNodeWithText("Restore finished", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("3 added", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Done", ignoreCase = true).performClick()
            assertEquals(listOf<BackupEvent>(BackupEvent.DismissResult), sent.all)
        }

    @Test
    fun `a failed section says some parts could not be restored`() =
        runComposeUiTest {
            val result = SectionResult.Failed("disk full")
            val rows = listOf(RunRow(BackupSectionId.History, "History", RunPhase.Failed, 0, 3, result))
            val summary = RestoreSummary(mapOf(BackupSectionId.History to result))
            show(loaded.copy(flow = BackupFlow.Finished(summary, rows)), Sent())
            onNodeWithText("Some parts could not be restored", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("disk full", ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { BackupScreen(loaded, {}, { "t$it" }, {}, { _, _ -> }, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
