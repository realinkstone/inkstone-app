package moe.boundless.desktop

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import app.inkstone.ui.app.security.InkLockTags
import kotlinx.coroutines.runBlocking
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.preferences.AppLockPreferences
import moe.boundless.desktop.app.desktopReportHeader
import moe.boundless.desktop.app.startDesktopGraph
import moe.boundless.desktop.images.DesktopImageLoader
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.ui.DesktopEnvironment
import moe.boundless.desktop.ui.DesktopRoot
import moe.boundless.feature.settings.appearance.LookService
import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.test.Test
import kotlin.test.assertTrue

/** The window over the real object graph with App Lock turned on: nothing of the app shows until the lock lets go. */
@OptIn(ExperimentalTestApi::class, kotlin.io.path.ExperimentalPathApi::class)
class AppLockWindowTest {
    @Test
    fun `a window with App Lock on shows the lock screen and none of the app until the lock is turned off`() =
        runComposeUiTest {
            val root = Files.createTempDirectory("boundless-lock")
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
                // On, with no PIN to check and no Windows Hello asked: Inkstone's lock offers only the way to turn itself off.
                runBlocking { koin.get<AppLockPreferences>().update { it.copy(isEnabled = true, useBiometric = false) } }
                val environment = DesktopEnvironment(koin, paths, images)
                setContent { if (shown.value) DesktopRoot(environment) }

                waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("No PIN to check.").fetchSemanticsNodes().isNotEmpty() }
                onNodeWithTag(InkLockTags.SCREEN).assertIsDisplayed()
                assertTrue(onAllNodesWithText("An empty shelf").fetchSemanticsNodes().isEmpty(), "the library is not in the tree")
                assertTrue(onAllNodesWithText("Discover").fetchSemanticsNodes().isEmpty(), "the sidebar is not in the tree")
                assertTrue(environment.keys.locked, "the window shortcuts stop while the lock holds")

                onNodeWithTag(InkLockTags.RESET).performClick()
                waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag(InkLockTags.CONFIRM_RESET).fetchSemanticsNodes().isNotEmpty() }
                onNodeWithText("Resetting turns App Lock off. You can set a new PIN in Settings.").assertIsDisplayed()
                onNodeWithTag(InkLockTags.CONFIRM_RESET).performClick()

                waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("An empty shelf").fetchSemanticsNodes().isNotEmpty() }
                assertTrue(!environment.keys.locked)
            } finally {
                shown.value = false
                waitForIdle()
                images.close()
                koin.close()
                root.deleteRecursively()
            }
        }
}
