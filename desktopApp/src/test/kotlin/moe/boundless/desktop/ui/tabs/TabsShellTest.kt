package moe.boundless.desktop.ui.tabs

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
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
import kotlin.test.Test

private const val TIMEOUT = 30_000L

/** The window of the app: Inkstone's sidebar lists the Follow tabs and each opens its page. */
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

    @Test
    fun `the sidebar lists Updates, Upcoming and History and each opens its page`() =
        withApp { _ ->
            untilShown("Library")
            val pages = listOf("Updates" to "Nothing new yet", "Upcoming" to "No guesses yet", "History" to "Nothing read yet")
            for ((tab, empty) in pages) {
                onAllNodes(hasText(tab) and hasClickAction()).onFirst().performClick()
                untilShown(empty)
                shot("tabs-app-${tab.lowercase()}")
            }
        }
}
