package moe.boundless.desktop

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.desktop.app.DesktopBuild
import moe.boundless.desktop.app.desktopReportHeader
import moe.boundless.desktop.app.startDesktopGraph
import moe.boundless.desktop.images.DesktopImageLoader
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.ui.DesktopEnvironment
import moe.boundless.desktop.ui.DesktopRoot
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.search.SearchTags
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.ui.app.library.LibraryTags
import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import moe.boundless.ui.app.search.SearchTags as MintSearchTags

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
    fun `a fresh install opens on an empty library with only the tabs this build draws`() =
        withApp {
            waitUntil(
                timeoutMillis = 30_000,
            ) { onAllNodesWithText("Your library is empty", ignoreCase = true).fetchSemanticsNodes().isNotEmpty() }

            onNodeWithText("Your library is empty", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("More").assertIsDisplayed()
            assertTrue(onAllNodesWithText("Library").fetchSemanticsNodes().isNotEmpty(), "the Library is listed")
            assertTrue(onAllNodesWithText("Browse").fetchSemanticsNodes().isNotEmpty(), "Browse is listed")
            assertEquals(1, onAllNodesWithText("History").fetchSemanticsNodes().size, "History is listed")
            assertEquals(1, onAllNodesWithText("Search").fetchSemanticsNodes().size, "Search is listed")
            shot("app-library")
        }

    @Test
    fun `an empty library leads to Browse, which says no source is installed and leads on to Sources`() =
        withApp {
            waitUntil(timeoutMillis = 30_000) { onAllNodesWithTag(LibraryTags.EMPTY_ACTION).fetchSemanticsNodes().isNotEmpty() }

            onNodeWithTag(LibraryTags.EMPTY_ACTION).performClick()

            waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("No sources installed").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Install a source in Sources").assertIsDisplayed()
            shot("app-browse")

            onNodeWithText("Install a source in Sources").performClick()
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isNotEmpty() }
        }

    @Test
    fun `the sidebar opens the Browse tab`() =
        withApp {
            waitUntil(
                timeoutMillis = 30_000,
            ) { onAllNodesWithText("Your library is empty", ignoreCase = true).fetchSemanticsNodes().isNotEmpty() }

            onNodeWithText("Browse").performClick()

            waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("What Reader is").fetchSemanticsNodes().isNotEmpty() }
        }

    @Test
    fun `the sidebar opens the Search tab, which with no source installed says so and leads on to Sources`() =
        withApp {
            waitUntil(
                timeoutMillis = 30_000,
            ) { onAllNodesWithText("Your library is empty", ignoreCase = true).fetchSemanticsNodes().isNotEmpty() }

            onNodeWithText("Search").performClick()

            waitUntil(timeoutMillis = 30_000) { onAllNodesWithTag(MintSearchTags.STATE).fetchSemanticsNodes().isNotEmpty() }
            shot("app-search")
            waitForIdle()
            onNodeWithTag(SearchTags.FIELD).assertIsFocused()
            onNodeWithTag(MintSearchTags.STATE_ACTION).performClick()
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isNotEmpty() }
        }

    @Test
    fun `Ctrl+3 opens the third tab of the sidebar, which is Search`() =
        withApp {
            waitUntil(
                timeoutMillis = 30_000,
            ) { onAllNodesWithText("Your library is empty", ignoreCase = true).fetchSemanticsNodes().isNotEmpty() }

            environment.keys.bus.emit(Shortcut.TabDigit(3))

            waitUntil(timeoutMillis = 30_000) { onAllNodesWithTag(MintSearchTags.STATE).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithTag(MintSearchTags.OPTIONS).assertIsDisplayed()

            environment.keys.bus.emit(Shortcut.TabDigit(2))

            waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("What Reader is").fetchSemanticsNodes().isNotEmpty() }
        }

    @Test
    fun `More opens About and Appearance and the back button returns`() =
        withApp {
            // The window stays covered until App Lock has read its settings, so wait for the library before using the sidebar.
            waitUntil(
                timeoutMillis = 30_000,
            ) { onAllNodesWithText("Your library is empty", ignoreCase = true).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("More").performClick()
            onNode(hasText("Appearance") and hasClickAction()).assertIsDisplayed()

            onNode(
                hasText("Reader ${DesktopBuild.VERSION} (${DesktopBuild.NUMBER})") and hasClickAction(),
            ).performScrollTo().performClick()
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Check for a newer version").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Version ${DesktopBuild.VERSION} (${DesktopBuild.NUMBER}) for Windows").assertIsDisplayed()
            shot("app-about")

            onNodeWithContentDescription("Back").performClick()
            onNode(hasText("Appearance") and hasClickAction()).performScrollTo().assertIsDisplayed()

            onNode(hasText("Appearance") and hasClickAction()).performScrollTo().performClick()
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Reduce Visual Effects").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Dark").assertIsDisplayed()
            shot("app-appearance")
        }

    @Test
    fun `choosing Light restyles the whole window`() =
        withApp {
            // The window stays covered until App Lock has read its settings, so wait for the library before using the sidebar.
            waitUntil(
                timeoutMillis = 30_000,
            ) { onAllNodesWithText("Your library is empty", ignoreCase = true).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("More").performClick()
            onNode(hasText("Appearance") and hasClickAction()).performScrollTo().performClick()
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Light").fetchSemanticsNodes().isNotEmpty() }

            onNodeWithText("Light").performClick()
            waitForIdle()
            shot("app-light")
        }
}
