package moe.boundless.desktop.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.platform.ClipboardWriter
import moe.boundless.desktop.ui.BackStack
import moe.boundless.desktop.ui.LocalBackStack
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.ShortcutBus
import moe.boundless.desktop.ui.Themed
import moe.boundless.desktop.ui.common.LocalClipboardWriter
import moe.boundless.feature.search.SearchEvent
import moe.boundless.feature.search.SearchUiState
import moe.boundless.ui.app.search.SearchGrids
import moe.boundless.ui.app.search.SearchTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Search tab as the desktop hosts it: the right click menu, the copy to the clipboard, Ctrl+F, F5 and Escape. */
@OptIn(ExperimentalTestApi::class)
class MintSearchHostTest {
    private val events = mutableListOf<SearchEvent>()
    private val copied = mutableListOf<String>()
    private val notices = mutableListOf<String>()
    private val bus = ShortcutBus()
    private val backs = BackStack()
    private val library = FakeLibrary()
    private var focus: FocusManager? = null

    private fun ComposeUiTest.show(
        state: SearchUiState,
        active: Boolean = true,
    ) = setContent {
        CompositionLocalProvider(
            LocalShortcuts provides bus,
            LocalBackStack provides backs,
            LocalClipboardWriter provides ClipboardWriter { text -> copied.add(text).let { true } },
        ) {
            Themed(notices = { notices += it }) {
                val manager = LocalFocusManager.current
                SideEffect { focus = manager }
                Box(Modifier.size(1000.dp, 720.dp)) { SearchContent(state, { events += it }, active, SearchGrids(), library = library) }
            }
        }
    }

    @Test
    fun `a right click on a cover offers to open it and save it and copy it`() =
        runComposeUiTest {
            show(MintSearchFixtures.oneCard())
            onNodeWithTag(SearchTags.card("alpha", "a0")).performMouseInput { rightClick() }
            onNodeWithText("Open title").assertExists()
            onNodeWithText("Add to library").assertExists()
            onNodeWithText("Copy title").assertExists()
        }

    @Test
    fun `Copy title puts the title on the clipboard and says so`() =
        runComposeUiTest {
            show(MintSearchFixtures.oneCard())
            onNodeWithTag(SearchTags.card("alpha", "a0")).performMouseInput { rightClick() }
            onNodeWithText("Copy title").performClick()
            assertEquals(listOf("The Tower Beyond"), copied)
            assertEquals(listOf("Title copied"), notices)
        }

    @Test
    fun `Add to library asks the library`() =
        runComposeUiTest {
            show(MintSearchFixtures.oneCard())
            onNodeWithTag(SearchTags.card("alpha", "a0")).performMouseInput { rightClick() }
            onNodeWithText("Add to library").performClick()
            assertEquals(listOf("alpha"), library.added.map { it.first })
        }

    @Test
    fun `Remove from library takes a saved cover out`() =
        runComposeUiTest {
            show(MintSearchFixtures.oneCard(saved = true))
            onNodeWithTag(SearchTags.card("alpha", "a0")).performMouseInput { rightClick() }
            onNodeWithText("Remove from library").performClick()
            assertEquals(listOf("alpha"), library.removed.map { it.first })
        }

    @Test
    fun `a click on a cover opens the title`() =
        runComposeUiTest {
            show(MintSearchFixtures.oneCard())
            onNodeWithTag(SearchTags.card("alpha", "a0")).performClick()
            assertEquals(listOf<SearchEvent>(SearchEvent.OpenTitle("alpha", "a0")), events)
        }

    @Test
    fun `a tab that opens is ready to type in`() =
        runComposeUiTest {
            show(MintSearchFixtures.idle())
            waitForIdle()
            onNodeWithTag(SearchTags.FIELD).assertIsFocused()
        }

    @Test
    fun `Ctrl+F brings the cursor back to the field`() =
        runComposeUiTest {
            show(MintSearchFixtures.results())
            waitForIdle()
            runOnIdle { focus?.clearFocus() }
            onNodeWithTag(SearchTags.FIELD).assertIsNotFocused()

            bus.emit(Shortcut.Find)
            waitForIdle()
            onNodeWithTag(SearchTags.FIELD).assertIsFocused()
        }

    @Test
    fun `a page over the tab does not take the keys meant for it`() =
        runComposeUiTest {
            show(MintSearchFixtures.results(), active = false)
            waitForIdle()
            onNodeWithTag(SearchTags.FIELD).assertIsNotFocused()

            bus.emit(Shortcut.Find)
            bus.emit(Shortcut.Refresh)
            waitForIdle()
            onNodeWithTag(SearchTags.FIELD).assertIsNotFocused()
            assertTrue(events.isEmpty())
        }

    @Test
    fun `F5 asks every source again while the tab is in front`() =
        runComposeUiTest {
            show(MintSearchFixtures.results())
            waitForIdle()

            bus.emit(Shortcut.Refresh)
            waitUntil(timeoutMillis = 10_000L) { events.isNotEmpty() }
            assertEquals(listOf<SearchEvent>(SearchEvent.Refresh), events)
        }

    @Test
    fun `Escape empties a field that has text and leaves an empty one alone`() =
        runComposeUiTest {
            show(MintSearchFixtures.idle())
            waitForIdle()
            assertFalse(backs.back(), "an empty field has nothing for Escape to do")

            onNodeWithTag(SearchTags.FIELD).performTextInput("tow")
            waitForIdle()
            assertTrue(backs.back())
            waitForIdle()
            assertEquals(SearchEvent.QueryChanged(""), events.last())
            assertFalse(backs.back())
        }
}
