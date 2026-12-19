package moe.boundless.desktop.ui.tabs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.SeriesRef
import moe.boundless.desktop.platform.ClipboardWriter
import moe.boundless.desktop.ui.BackStack
import moe.boundless.desktop.ui.LocalBackStack
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.ShortcutBus
import moe.boundless.desktop.ui.Themed
import moe.boundless.desktop.ui.common.LocalClipboardWriter
import moe.boundless.feature.library.tabs.UpdatesEvent
import moe.boundless.feature.library.tabs.UpdatesUiState
import moe.boundless.ui.app.updates.UpdatesTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val TIMEOUT = 10_000L

/** The Updates page as the desktop hosts it: the right click menu, the copy to the clipboard, F5 and Escape. */
@OptIn(ExperimentalTestApi::class)
class MintUpdatesHostTest {
    private val alpha = SeriesRef("alpha", "a")
    private val feed = MintUpdatesFixtures.feed()
    private val events = mutableListOf<UpdatesEvent>()
    private val copied = mutableListOf<String>()
    private val notices = mutableListOf<String>()
    private val bus = ShortcutBus()
    private val backs = BackStack()

    private fun ComposeUiTest.show(
        state: UpdatesUiState = feed,
        active: Boolean = true,
        onBack: (() -> Unit)? = null,
    ) = setContent {
        CompositionLocalProvider(
            LocalShortcuts provides bus,
            LocalBackStack provides backs,
            LocalClipboardWriter provides ClipboardWriter { text -> copied.add(text).let { true } },
        ) {
            Themed(notices = { notices += it }) {
                Box(Modifier.size(1000.dp, 720.dp)) { UpdatesContent(state, { events += it }, active, onBack = onBack) }
            }
        }
    }

    @Test
    fun `a right click on a title offers to open it or copy it`() =
        runComposeUiTest {
            show()

            onNodeWithText("The Tower Beyond").performMouseInput { rightClick() }
            onNodeWithText("Copy title").performClick()
            assertEquals(listOf("The Tower Beyond"), copied)
            assertEquals(listOf("Title copied"), notices)

            onNodeWithText("The Tower Beyond").performMouseInput { rightClick() }
            onNodeWithText("Open title").performClick()
            assertEquals(listOf<UpdatesEvent>(UpdatesEvent.OpenTitle(alpha)), events)
        }

    @Test
    fun `a click opens the title`() =
        runComposeUiTest {
            show()
            // The wide poster takes more of a 1000dp window, so the row waits below it.
            onNodeWithTag(UpdatesTags.LIST).performScrollToNode(hasText("Quiet Harbor"))
            onNodeWithText("Quiet Harbor").performClick()
            assertEquals(listOf<UpdatesEvent>(UpdatesEvent.OpenTitle(SeriesRef("alpha", "b"))), events)
        }

    @Test
    fun `F5 checks while the page is in front and nothing happens behind another page`() =
        runComposeUiTest {
            var active by mutableStateOf(true)
            setContent {
                CompositionLocalProvider(LocalShortcuts provides bus) {
                    Themed {
                        Box(Modifier.size(1000.dp, 720.dp)) { UpdatesContent(feed, { events += it }, active) }
                    }
                }
            }
            waitForIdle()

            bus.emit(Shortcut.Refresh)
            waitUntil(timeoutMillis = TIMEOUT) { events.isNotEmpty() }
            assertEquals(listOf<UpdatesEvent>(UpdatesEvent.CheckNow), events)

            active = false
            waitForIdle()
            bus.emit(Shortcut.Refresh)
            waitForIdle()
            assertEquals(1, events.size, "a page behind another one does not take the key")
        }

    @Test
    fun `pushed over the window the page has a back button, and Escape closes it`() =
        runComposeUiTest {
            var closed = 0
            show(onBack = { closed++ })

            onNodeWithTag(UpdatesTags.BACK).assertIsDisplayed()
            assertTrue(backs.back())
            assertEquals(1, closed)
        }

    @Test
    fun `as a tab the page has no back button and leaves Escape alone`() =
        runComposeUiTest {
            show()

            onNodeWithTag(UpdatesTags.BACK).assertDoesNotExist()
            assertFalse(backs.back())
        }
}
