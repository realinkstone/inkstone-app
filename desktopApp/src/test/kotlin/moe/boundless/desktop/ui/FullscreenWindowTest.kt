package moe.boundless.desktop.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.desktop.platform.LocalWindowFrame
import moe.boundless.desktop.ui.browse.BrowseWorld
import moe.boundless.desktop.ui.browse.MemoryPreferences
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.feature.shell.AppLinkRequests
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val TIMEOUT = 30_000L

/**
 * The real window of the app, shell and pages, with a frame that counts what the window is asked: F11 reaches the full screen
 * exactly once on any page (a second handler of the key anywhere would toggle twice, which is no toggle at all), and Escape gives the
 * screen back before it closes the page.
 */
@OptIn(ExperimentalTestApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class FullscreenWindowTest {
    private fun withApp(block: ComposeUiTest.(DesktopEnvironment, CountingFrame, BrowseWorld) -> Unit) =
        runComposeUiTest {
            val world = BrowseWorld(preferences = MemoryPreferences())
            val shown = mutableStateOf(true)
            val frame = CountingFrame()
            try {
                world.koin.get<LookService>().start(LookPlatform.Windows)
                val environment = DesktopEnvironment(world.koin, world.paths, world.images)
                setContent { if (shown.value) CompositionLocalProvider(LocalWindowFrame provides frame) { DesktopRoot(environment) } }
                waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithText("Library").fetchSemanticsNodes().isNotEmpty() }
                block(environment, frame, world)
            } finally {
                shown.value = false
                waitForIdle()
                world.close()
            }
        }

    private fun press(
        environment: DesktopEnvironment,
        key: Key,
    ) = environment.keys.onKey(KeyEvent(key = key, type = KeyEventType.KeyDown))

    @Test
    fun `F11 in the window asks for the screen once and again to give it back`() =
        withApp { environment, frame, _ ->
            assertTrue(press(environment, Key.F11))
            waitForIdle()
            assertEquals(1, frame.toggles, "one key, one handler")
            assertTrue(frame.fullscreen)

            assertTrue(press(environment, Key.F11))
            waitForIdle()
            assertEquals(2, frame.toggles)
            assertFalse(frame.fullscreen)
        }

    @Test
    fun `F11 works the same over a page that was opened on top of the tabs`() =
        withApp { environment, frame, world ->
            world.koin.get<AppLinkRequests>().offer("boundless://updates")
            waitUntil(timeoutMillis = TIMEOUT) {
                onAllNodesWithText("New chapters from your library show up here, newest first.").fetchSemanticsNodes().isNotEmpty()
            }

            assertTrue(press(environment, Key.F11))
            waitForIdle()
            assertEquals(1, frame.toggles)
            assertTrue(frame.fullscreen)
        }

    @Test
    fun `Escape gives the screen back first and the page stays`() =
        withApp { environment, frame, world ->
            world.koin.get<AppLinkRequests>().offer("boundless://updates")
            waitUntil(timeoutMillis = TIMEOUT) {
                onAllNodesWithText("New chapters from your library show up here, newest first.").fetchSemanticsNodes().isNotEmpty()
            }
            press(environment, Key.F11)
            waitForIdle()
            assertTrue(frame.fullscreen)

            assertTrue(press(environment, Key.Escape))
            waitForIdle()

            assertFalse(frame.fullscreen)
            assertEquals(2, frame.toggles)
            assertTrue(
                onAllNodesWithText("New chapters from your library show up here, newest first.").fetchSemanticsNodes().isNotEmpty(),
                "the page is still open",
            )
        }
}
