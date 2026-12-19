package moe.boundless.ui.app.settings.pages

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.common.UserMessage
import moe.boundless.feature.backup.icloud.DeviceReading
import moe.boundless.feature.backup.icloud.ICloudDevice
import moe.boundless.feature.backup.icloud.ICloudSnapshotInfo
import moe.boundless.feature.backup.icloud.ICloudSnapshotState
import moe.boundless.feature.backup.icloud.ICloudSyncEvent
import moe.boundless.feature.backup.icloud.ICloudSyncUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ICloudSyncScreenTest {
    private val loaded =
        ICloudSyncUiState(
            isLoaded = true,
            available = true,
            enabled = true,
            ownName = "My iPhone",
            snapshot = ICloudSnapshotState.None,
        )
    private val reading = DeviceReading("src", "manga", "ch1", "Solo Leveling", "Chapter 9", 0.5, false)

    private fun ComposeUiTest.tap(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun ComposeUiTest.show(
        state: ICloudSyncUiState,
        sent: Sent<ICloudSyncEvent>,
        open: (String, String, String) -> Unit = { _, _, _ -> },
    ) = mint { ICloudSyncScreen(state, sent.send, { "t$it" }, { "ago$it" }, open, {}, animate = false) }

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            show(ICloudSyncUiState(), Sent())
            onNodeWithTag("icloud_list").assertIsDisplayed()
            onNodeWithTag("icloud_enabled").assertDoesNotExist()
            onNodeWithTag("icloud_status").assertDoesNotExist()
        }

    @Test
    fun `the status words checking available and not available`() =
        runComposeUiTest {
            show(loaded.copy(available = null), Sent())
            onNodeWithText("Checking", ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `available reads available`() =
        runComposeUiTest {
            show(loaded, Sent())
            onNodeWithText("Available", ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `not available asks to sign in to icloud and a tap refreshes`() =
        runComposeUiTest {
            val sent = Sent<ICloudSyncEvent>()
            show(loaded.copy(available = false), sent)
            onNodeWithText("Not available", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Sign in to iCloud in the Settings app to use this.", ignoreCase = true).assertIsDisplayed()
            tap("icloud_status")
            assertEquals(listOf<ICloudSyncEvent>(ICloudSyncEvent.Refresh), sent.all)
        }

    @Test
    fun `each switch sends the opposite of its value`() =
        runComposeUiTest {
            val sent = Sent<ICloudSyncEvent>()
            show(loaded, sent)
            tap("icloud_enabled")
            tap("icloud_auto")
            tap("icloud_wifi_only")
            tap("icloud_handoff")
            assertEquals(
                listOf(
                    ICloudSyncEvent.SetEnabled(false),
                    ICloudSyncEvent.SetAutoSync(false),
                    ICloudSyncEvent.SetWifiOnly(true),
                    ICloudSyncEvent.SetHandoff(false),
                ),
                sent.all,
            )
        }

    @Test
    fun `sync now sends its event`() =
        runComposeUiTest {
            val sent = Sent<ICloudSyncEvent>()
            show(loaded, sent)
            tap("icloud_sync_now")
            assertEquals(listOf<ICloudSyncEvent>(ICloudSyncEvent.SyncNow), sent.all)
        }

    @Test
    fun `sync now is off with sync off or icloud missing`() =
        runComposeUiTest {
            show(loaded.copy(enabled = false), Sent())
            onNodeWithTag("icloud_sync_now").performScrollTo().assertIsNotEnabled()
        }

    @Test
    fun `sync now is off where icloud is not available`() =
        runComposeUiTest {
            show(loaded.copy(available = false), Sent())
            onNodeWithTag("icloud_sync_now").performScrollTo().assertIsNotEnabled()
        }

    @Test
    fun `a sync under way has no button`() =
        runComposeUiTest {
            show(loaded.copy(syncing = true), Sent())
            onNodeWithTag("icloud_sync_now").assertDoesNotExist()
            onNodeWithText("Syncing", ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `the last sync shows its time or never`() =
        runComposeUiTest {
            show(loaded.copy(lastSyncedAtEpochMillis = 321), Sent())
            onNodeWithText("t321", ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `never synced says never`() =
        runComposeUiTest {
            show(loaded, Sent())
            onNodeWithText("Never", ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `this device shows its name and what it read and renames`() =
        runComposeUiTest {
            val sent = Sent<ICloudSyncEvent>()
            show(loaded.copy(deviceName = "Old", ownReading = reading), sent)
            onNodeWithText("My iPhone (this device)", ignoreCase = true).performScrollTo().assertIsDisplayed()
            onNodeWithText("Solo Leveling / Chapter 9 / 50%", ignoreCase = true).assertIsDisplayed()
            tap("icloud_device_name")
            onNodeWithText("Device name", ignoreCase = true).assertIsDisplayed()
            onNode(hasSetTextAction()).performTextReplacement("Old two")
            onNodeWithText("Save", ignoreCase = true).performClick()
            assertEquals(listOf<ICloudSyncEvent>(ICloudSyncEvent.SetDeviceName("Old two")), sent.all)
        }

    @Test
    fun `a cancelled rename sends nothing`() =
        runComposeUiTest {
            val sent = Sent<ICloudSyncEvent>()
            show(loaded, sent)
            tap("icloud_device_name")
            onNodeWithText("Cancel", ignoreCase = true).performClick()
            assertTrue(sent.all.isEmpty())
            onNodeWithText("Device name", ignoreCase = true).assertDoesNotExist()
        }

    @Test
    fun `another device shows its reading and opens it on a tap`() =
        runComposeUiTest {
            val opened = mutableListOf<Triple<String, String, String>>()
            val device = ICloudDevice("d1", "iPad", "ios", 10, reading)
            show(loaded.copy(devices = listOf(device)), Sent(), open = { a, b, c -> opened += Triple(a, b, c) })
            onNodeWithText("ago10", ignoreCase = true).performScrollTo().assertIsDisplayed()
            tap("icloud_device_d1")
            assertEquals(listOf(Triple("src", "manga", "ch1")), opened)
        }

    @Test
    fun `a device with nothing read opens nothing`() =
        runComposeUiTest {
            val opened = mutableListOf<String>()
            show(loaded.copy(devices = listOf(ICloudDevice("d2", "Mac", "macos", 5, null))), Sent(), open = { a, _, _ -> opened += a })
            onNodeWithTag("icloud_device_d2").performScrollTo().performClick()
            assertEquals(emptyList(), opened)
        }

    @Test
    fun `no other device says to open another`() =
        runComposeUiTest {
            show(loaded, Sent())
            onNodeWithText("Open Reader on another device", substring = true, ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `the snapshot shows its counts and deletes after asking`() =
        runComposeUiTest {
            val sent = Sent<ICloudSyncEvent>()
            val info = ICloudSnapshotInfo(titles = 3, categories = 2, historyRows = 9, sizeBytes = 100, writtenAtEpochMillis = 44)
            show(loaded.copy(snapshot = ICloudSnapshotState.Present(info)), sent)
            onNodeWithText("3 titles / 2 categories / 9 history rows", ignoreCase = true).performScrollTo().assertIsDisplayed()
            onNodeWithText("t44", substring = true, ignoreCase = true).performScrollTo().assertIsDisplayed()
            tap("icloud_delete")
            assertTrue(sent.all.isEmpty())
            onNodeWithText("Delete iCloud snapshot?", ignoreCase = true).assertIsDisplayed()
            onNode(
                hasText("Delete iCloud snapshot", ignoreCase = true) and hasClickAction() and !hasTestTag("icloud_delete"),
            ).performClick()
            assertEquals(listOf<ICloudSyncEvent>(ICloudSyncEvent.DeleteSnapshot), sent.all)
        }

    @Test
    fun `delete is off while syncing`() =
        runComposeUiTest {
            val info = ICloudSnapshotInfo(1, 1, 1, 1, null)
            show(loaded.copy(snapshot = ICloudSnapshotState.Present(info), available = false), Sent())
            onNodeWithTag("icloud_delete").performScrollTo().assertIsNotEnabled()
        }

    @Test
    fun `no snapshot says so`() =
        runComposeUiTest {
            show(loaded, Sent())
            onNodeWithText("No snapshot yet", ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `a failed snapshot read shows the reason and a tap retries`() =
        runComposeUiTest {
            val sent = Sent<ICloudSyncEvent>()
            show(loaded.copy(snapshot = ICloudSnapshotState.Failed("iCloud is full")), sent)
            onNodeWithText("iCloud is full", ignoreCase = true).performScrollTo().performClick()
            assertEquals(listOf<ICloudSyncEvent>(ICloudSyncEvent.Refresh), sent.all)
        }

    @Test
    fun `a notice shows and a tap reports it shown`() =
        runComposeUiTest {
            val sent = Sent<ICloudSyncEvent>()
            show(loaded.copy(message = UserMessage(6, "Sync waits for Wi-Fi")), sent)
            onNodeWithText("Sync waits for Wi-Fi", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Sync waits for Wi-Fi", ignoreCase = true).performClick()
            assertTrue(ICloudSyncEvent.MessageShown(6) in sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { ICloudSyncScreen(loaded, {}, { "t$it" }, { "ago$it" }, { _, _, _ -> }, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
