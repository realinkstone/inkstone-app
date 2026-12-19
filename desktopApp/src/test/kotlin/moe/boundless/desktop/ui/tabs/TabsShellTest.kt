package moe.boundless.desktop.ui.tabs

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.runBlocking
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.preferences.NavLayoutPreferences
import moe.boundless.desktop.ui.DesktopEnvironment
import moe.boundless.desktop.ui.DesktopRoot
import moe.boundless.desktop.ui.browse.BrowseWorld
import moe.boundless.desktop.ui.browse.MemoryPreferences
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.feature.shell.AppLinkRequests
import moe.boundless.ui.app.updates.UpdatesTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val TIMEOUT = 30_000L

/** The window of the app with the three extra tabs switched on: the sidebar lists them, each opens its page, and links reach them. */
@OptIn(ExperimentalTestApi::class)
class TabsShellTest {
    private lateinit var environment: DesktopEnvironment

    private fun withApp(
        saved: Int = 0,
        block: ComposeUiTest.(BrowseWorld) -> Unit,
    ) = runComposeUiTest {
        val world = BrowseWorld(preferences = MemoryPreferences())
        val shown = mutableStateOf(true)
        try {
            world.koin.get<LookService>().start(LookPlatform.Windows)
            runBlocking { world.koin.get<NavLayoutPreferences>().update { NavLayout(hidden = emptySet()) } }
            repeat(saved) { world.saveWithNew("m${it + 1}", known = 5, seen = 7 + it) }
            environment = DesktopEnvironment(world.koin, world.paths, world.images)
            setContent { if (shown.value) DesktopRoot(environment) }
            block(world)
        } finally {
            shown.value = false
            waitForIdle()
            world.close()
        }
    }

    private fun ComposeUiTest.untilShown(
        text: String,
        ignoreCase: Boolean = false,
    ) = waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithText(text, ignoreCase = ignoreCase).fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.untilDescribed(description: String) =
        waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.untilTagged(tag: String) =
        waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun `the sidebar lists Updates, Upcoming and Stats and each tab opens its page`() =
        withApp { _ ->
            untilShown("Updates")
            assertEquals(1, onAllNodesWithText("Upcoming").fetchSemanticsNodes().size, "Upcoming is listed")
            assertEquals(1, onAllNodesWithText("Stats").fetchSemanticsNodes().size, "Stats is listed")

            onNodeWithText("Updates").performClick()
            untilTagged(UpdatesTags.EMPTY)
            shot("tabs-app-updates")

            onNodeWithText("Upcoming").performClick()
            untilShown("Nothing predicted yet")
            shot("tabs-app-upcoming")

            onNodeWithText("Stats").performClick()
            untilDescribed("Nothing read yet")
            shot("tabs-app-stats")
        }

    @Test
    fun `a link to the updates opens the page over the window, and Escape closes it`() =
        withApp(saved = 2) { world ->
            untilShown("Library")

            world.koin.get<AppLinkRequests>().offer("boundless://updates")

            untilShown("2 titles with new chapters", ignoreCase = true)
            onNodeWithContentDescription("Back").assertIsDisplayed()
            shot("tabs-app-updates-pushed")

            environment.keys.back.back()
            waitForIdle()
            assertTrue(
                onAllNodesWithText("2 titles with new chapters", ignoreCase = true).fetchSemanticsNodes().isEmpty(),
                "the page is closed",
            )
        }

    @Test
    fun `links to the upcoming page and to the statistics open them`() =
        withApp { world ->
            untilShown("Library")

            world.koin.get<AppLinkRequests>().offer("boundless://upcoming")
            untilShown("Nothing predicted yet")
            onNodeWithContentDescription("Back").performClick()
            waitForIdle()

            world.koin.get<AppLinkRequests>().offer("boundless://stats")
            untilDescribed("Nothing read yet")
        }
}
