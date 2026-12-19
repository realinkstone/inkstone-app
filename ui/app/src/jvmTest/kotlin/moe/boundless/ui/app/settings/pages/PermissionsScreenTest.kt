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
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.feature.settings.permissions.PermissionAction
import moe.boundless.feature.settings.permissions.PermissionId
import moe.boundless.feature.settings.permissions.PermissionItem
import moe.boundless.feature.settings.permissions.PermissionStatus
import moe.boundless.feature.settings.permissions.PermissionsEvent
import moe.boundless.feature.settings.permissions.PermissionsUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class PermissionsScreenTest {
    private val items =
        listOf(
            PermissionItem(PermissionId.Notifications, PermissionStatus.NotAsked, PermissionAction.Allow),
            PermissionItem(PermissionId.Background, PermissionStatus.Denied, PermissionAction.OpenSettings),
            PermissionItem(PermissionId.DownloadFolder, PermissionStatus.NotReady, PermissionAction.ChooseFolder),
            PermissionItem(PermissionId.MobileData, PermissionStatus.Granted, PermissionAction.NoAction),
        )
    private val loaded = PermissionsUiState(isLoaded = true, items = items, attention = 3)

    private fun ComposeUiTest.tap(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            mint { PermissionsScreen(PermissionsUiState(), {}, {}, {}, animate = false) }
            onNodeWithTag("permissions_list").assertIsDisplayed()
            onNodeWithTag("permissions_summary").assertDoesNotExist()
            onNodeWithTag("permissions_row_notifications").assertDoesNotExist()
        }

    @Test
    fun `the summary counts what needs attention`() =
        runComposeUiTest {
            mint { PermissionsScreen(loaded, {}, {}, {}, animate = false) }
            onNodeWithText("3 need attention", ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `nothing to fix reads everything is set`() =
        runComposeUiTest {
            mint { PermissionsScreen(loaded.copy(attention = 0), {}, {}, {}, animate = false) }
            onNodeWithText("Everything is set", ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `allow requests that permission`() =
        runComposeUiTest {
            val sent = Sent<PermissionsEvent>()
            mint { PermissionsScreen(loaded, sent.send, {}, {}, animate = false) }
            tap("permissions_action_notifications")
            assertEquals(listOf<PermissionsEvent>(PermissionsEvent.Request(PermissionId.Notifications)), sent.all)
        }

    @Test
    fun `open settings sends the open for that permission`() =
        runComposeUiTest {
            val sent = Sent<PermissionsEvent>()
            mint { PermissionsScreen(loaded, sent.send, {}, {}, animate = false) }
            tap("permissions_action_background")
            assertEquals(listOf<PermissionsEvent>(PermissionsEvent.OpenSettings(PermissionId.Background)), sent.all)
        }

    @Test
    fun `choose folder calls the picker and sends no event`() =
        runComposeUiTest {
            val sent = Sent<PermissionsEvent>()
            var picks = 0
            mint { PermissionsScreen(loaded, sent.send, { picks++ }, {}, animate = false) }
            tap("permissions_action_downloadfolder")
            assertEquals(1, picks)
            assertTrue(sent.all.isEmpty())
        }

    @Test
    fun `a permission with no fix has no button`() =
        runComposeUiTest {
            mint { PermissionsScreen(loaded, {}, {}, {}, animate = false) }
            onNodeWithTag("permissions_row_mobiledata").assertExists()
            onNodeWithTag("permissions_action_mobiledata").assertDoesNotExist()
        }

    @Test
    fun `a busy page turns every button off`() =
        runComposeUiTest {
            mint { PermissionsScreen(loaded.copy(busy = true), {}, {}, {}, animate = false) }
            onNodeWithTag("permissions_action_notifications").performScrollTo().assertIsNotEnabled()
            onNodeWithTag("permissions_action_background").performScrollTo().assertIsNotEnabled()
        }

    @Test
    fun `each row words its own status`() =
        runComposeUiTest {
            mint { PermissionsScreen(loaded, {}, {}, {}, animate = false) }
            onNode(
                hasText("Not asked yet", ignoreCase = true) and hasAnyAncestor(hasTestTag("permissions_row_notifications")),
            ).assertExists()
            onNode(hasText("Off", ignoreCase = true) and hasAnyAncestor(hasTestTag("permissions_row_background"))).assertExists()
            onNode(
                hasText("t open", substring = true, ignoreCase = true) and hasAnyAncestor(hasTestTag("permissions_row_downloadfolder")),
            ).assertExists()
            onNode(hasText("On", ignoreCase = true) and hasAnyAncestor(hasTestTag("permissions_row_mobiledata"))).assertExists()
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { PermissionsScreen(loaded, {}, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
