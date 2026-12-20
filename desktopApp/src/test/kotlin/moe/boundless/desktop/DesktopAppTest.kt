package moe.boundless.desktop

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.desktop.app.desktopReportHeader
import moe.boundless.desktop.app.startDesktopGraph
import moe.boundless.desktop.images.DesktopImageLoader
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.ui.DesktopEnvironment
import moe.boundless.desktop.ui.DesktopRoot
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.settings.appearance.LookService
import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.test.Test
import kotlin.test.assertTrue

/** The window of the app over the real object graph and a real folder, driven the way a person drives it. No display is needed. */
@OptIn(ExperimentalTestApi::class, kotlin.io.path.ExperimentalPathApi::class)
class DesktopAppTest {
    private lateinit var environment: DesktopEnvironment

    private fun withApp(block: androidx.compose.ui.test.ComposeUiTest.() -> Unit) =
        runComposeUiTest {
            val root = Files.createTempDirectory("boundless-app")
            val paths = DesktopPaths(root.resolve("Boundless"))
            val koin = startDesktopGraph(paths, desktopReportHeader())
            val images = DesktopImageLoader(koin.get(), koin.get(), paths.cacheDirectory.resolve("images"))
            val shown = mutableStateOf(true)
            try {
                koin.get<LookService>().start(LookPlatform.Windows)
                // A fresh install opens on Onboarding; these tests are about the app behind it.
                kotlinx.coroutines.runBlocking {
                    val look = koin.get<moe.boundless.core.preferences.AppearancePreferences>()
                    look.ensureFirstRun(LookPlatform.Windows)
                    look.completeOnboarding()
                }
                environment = DesktopEnvironment(koin, paths, images)
                setContent { if (shown.value) DesktopRoot(environment) }
                block()
            } finally {
                // The window goes first, so its state holders stop before the database they write to is closed.
                shown.value = false
                waitForIdle()
                images.close()
                koin.close()
                root.deleteRecursively()
            }
        }

    @Test
    fun `a fresh install opens on an empty shelf beside Inkstone's sidebar`() =
        withApp {
            waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("An empty shelf").fetchSemanticsNodes().isNotEmpty() }

            onNodeWithText("An empty shelf").assertIsDisplayed()
            assertTrue(onAllNodesWithText("Inkstone").fetchSemanticsNodes().isNotEmpty(), "the sidebar carries the name")
            for (tab in listOf("Library", "Discover", "Search", "Updates", "Upcoming", "History", "Extensions", "Settings")) {
                assertTrue(onAllNodes(hasText(tab) and hasClickAction()).fetchSemanticsNodes().isNotEmpty(), "$tab is listed")
            }
            assertTrue(onAllNodesWithText("More").fetchSemanticsNodes().isEmpty(), "the old shell's More tab is gone")
            shot("app-library")
        }

    @Test
    fun `the sidebar opens Search and Settings`() =
        withApp {
            waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("An empty shelf").fetchSemanticsNodes().isNotEmpty() }

            onAllNodes(hasText("Search") and hasClickAction()).onFirst().performClick()
            waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("Find anything.").fetchSemanticsNodes().isNotEmpty() }
            shot("app-search")

            onAllNodes(hasText("Settings") and hasClickAction()).onFirst().performClick()
            waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("Make it yours.").fetchSemanticsNodes().isNotEmpty() }
            shot("app-settings")
        }
}
