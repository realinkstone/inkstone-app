package moe.boundless.ui.app.settings.pages

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.common.UserMessage
import moe.boundless.feature.downloads.folder.DownloadsFolderEvent
import moe.boundless.feature.downloads.folder.DownloadsFolderUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DownloadsFolderScreenTest {
    private val own = DownloadsFolderUiState(current = "/data/app/downloads", isDefault = true)
    private val chosen = DownloadsFolderUiState(current = "/Volumes/Drive/Chapters", isDefault = false)

    @Test
    fun `the default folder shows app storage and no way back`() =
        runComposeUiTest {
            mint { DownloadsFolderScreen(own, {}, {}, {}, {}, animate = false) }
            onNodeWithTag("downloadsfolder_screen").assertIsDisplayed()
            onNodeWithText("App storage", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("/data/app/downloads", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("downloadsfolder_use_app").assertDoesNotExist()
        }

    @Test
    fun `choose a folder calls the picker`() =
        runComposeUiTest {
            var picks = 0
            val sent = Sent<DownloadsFolderEvent>()
            mint { DownloadsFolderScreen(own, sent.send, { picks++ }, {}, {}, animate = false) }
            onNodeWithTag("downloadsfolder_choose").performScrollTo().performClick()
            assertEquals(1, picks)
            assertTrue(sent.all.isEmpty())
        }

    @Test
    fun `a chosen folder shows its path and use app storage moves back`() =
        runComposeUiTest {
            var backToApp = 0
            val sent = Sent<DownloadsFolderEvent>()
            mint { DownloadsFolderScreen(chosen, sent.send, {}, { backToApp++ }, {}, animate = false) }
            onNodeWithText("Your folder", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("/Volumes/Drive/Chapters", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("downloadsfolder_use_app").performScrollTo().performClick()
            assertEquals(1, backToApp)
            assertEquals(listOf<DownloadsFolderEvent>(DownloadsFolderEvent.UseDefault), sent.all)
        }

    @Test
    fun `a folder that could not open says the app folder is in use`() =
        runComposeUiTest {
            mint { DownloadsFolderScreen(own.copy(fellBack = true), {}, {}, {}, {}, animate = false) }
            onNodeWithText("could not be opened", substring = true, ignoreCase = true).assertIsDisplayed()
        }

    @Test
    fun `while moving the picker is gone and use app storage is off`() =
        runComposeUiTest {
            mint { DownloadsFolderScreen(chosen.copy(moving = 0.42f), {}, {}, {}, {}, animate = false) }
            onNodeWithTag("downloadsfolder_choose").assertDoesNotExist()
            onNodeWithText("Moving 42%", substring = true, ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("downloadsfolder_use_app").assertIsNotEnabled()
        }

    @Test
    fun `a notice shows and a tap dismisses it`() =
        runComposeUiTest {
            val sent = Sent<DownloadsFolderEvent>()
            mint { DownloadsFolderScreen(own.copy(message = UserMessage(7, "Moved 3 chapters")), sent.send, {}, {}, {}, animate = false) }
            onNodeWithText("Moved 3 chapters", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Moved 3 chapters", ignoreCase = true).performClick()
            assertTrue(DownloadsFolderEvent.DismissMessage in sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { DownloadsFolderScreen(own, {}, {}, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
