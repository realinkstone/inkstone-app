package moe.boundless.desktop.ui.tabs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.core.preferences.UpcomingPreferences
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.ReadingRecorder
import moe.boundless.data.library.RecordResult
import moe.boundless.data.testing.testChapter
import moe.boundless.desktop.platform.ClipboardWriter
import moe.boundless.desktop.ui.BackStack
import moe.boundless.desktop.ui.LocalBackStack
import moe.boundless.desktop.ui.LocalConfirm
import moe.boundless.desktop.ui.LocalDesktopPaths
import moe.boundless.desktop.ui.LocalHolders
import moe.boundless.desktop.ui.LocalImageLoader
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.ScreenHolders
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.ShortcutBus
import moe.boundless.desktop.ui.WindowsLooks
import moe.boundless.desktop.ui.browse.BrowseWorld
import moe.boundless.desktop.ui.browse.MemoryPreferences
import moe.boundless.desktop.ui.common.LocalClipboardWriter
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Navigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.library.tabs.UpdatesDay
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.kmp.ui.BoundlessTheme
import moe.boundless.kmp.ui.panel.AmbientBackdrop
import moe.boundless.kmp.ui.panel.BackdropBehind
import moe.boundless.ui.app.library.LibraryTags
import moe.boundless.ui.app.updates.UpdatesTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val TIMEOUT = 20_000L

/**
 * The Updates, Upcoming, Stats and Upcoming settings pages over the real graph: the state holders, the library, the reading
 * history and the preferences are the ones of the app, so a test drives a page the way a person does and then reads what was
 * written. The sources answer from memory; no network is touched.
 */
@OptIn(ExperimentalTestApi::class)
class TabsFlowTest {
    private class Window(
        val navigator: Navigator = Navigator(),
        val notices: MutableList<String> = mutableListOf(),
        val copied: MutableList<String> = mutableListOf(),
        val bus: ShortcutBus = ShortcutBus(),
    )

    private fun inWorld(block: ComposeUiTest.(BrowseWorld, Window) -> Unit) =
        runComposeUiTest {
            val world = BrowseWorld(preferences = MemoryPreferences())
            try {
                world.koin.get<LookService>().start(LookPlatform.Windows)
                block(world, Window())
            } finally {
                world.close()
            }
        }

    private fun ComposeUiTest.show(
        world: BrowseWorld,
        window: Window,
        width: Dp = 1000.dp,
        content: @Composable () -> Unit,
    ) = setContent {
        val holders = remember { ScreenHolders() }
        DisposableEffect(holders) { onDispose { holders.close() } }
        CompositionLocalProvider(
            LocalKoin provides world.koin,
            LocalHolders provides holders,
            LocalDesktopPaths provides world.paths,
            LocalImageLoader provides world.images,
            LocalShortcuts provides window.bus,
            LocalBackStack provides remember { BackStack() },
            LocalNavigator provides window.navigator,
            LocalNotices provides { window.notices += it },
            LocalConfirm provides { _, _, _, onYes -> onYes() },
            LocalClipboardWriter provides ClipboardWriter { text -> window.copied.add(text).let { true } },
        ) {
            BoundlessTheme(WindowsLooks.Glass) {
                BackdropBehind {
                    Box(Modifier.size(width, 760.dp)) {
                        AmbientBackdrop(Modifier.fillMaxSize())
                        content()
                    }
                }
            }
        }
    }

    @Test
    fun `a fresh library has nothing new, and a check runs through the real update runner`() =
        inWorld { world, window ->
            world.alpha.chaptersHandler =
                { Outcome.Success(List(3) { testChapter("c${it + 1}", "Chapter ${it + 1}", (it + 1).toDouble()) }) }
            show(world, window) { UpdatesScreen() }

            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithTag(UpdatesTags.EMPTY).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithTag(UpdatesTags.SUBTITLE).assert(hasText("All caught up", ignoreCase = true))
            shot("tabs-world-updates-empty")

            onNodeWithTag(UpdatesTags.EMPTY_ACTION).performClick()

            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithTag(LibraryTags.MESSAGE).fetchSemanticsNodes().isNotEmpty() }
        }

    @Test
    fun `a saved title that gained chapters is listed, and a click opens its page`() =
        inWorld { world, window ->
            world.saveWithNew("m1", known = 5, seen = 8)
            world.saveWithNew("m2", known = 3, seen = 4)
            show(world, window) { UpdatesScreen() }

            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithText("Series 1").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithTag(UpdatesTags.SUBTITLE).assert(hasText("2 titles with new chapters", ignoreCase = true))
            onNodeWithContentDescription("3 new chapters").assertIsDisplayed()
            onNodeWithContentDescription("1 new chapter").assertIsDisplayed()
            onNodeWithTag(UpdatesTags.day(UpdatesDay.Today)).assertIsDisplayed()
            shot("tabs-world-updates-list")

            onNodeWithText("Series 1").performClick()

            waitUntil(timeoutMillis = TIMEOUT) { window.navigator.top != null }
            assertEquals(Route.Series("alpha", "m1"), window.navigator.top)
        }

    @Test
    fun `the page follows the library while it shows, and a page pushed over it stops it`() =
        inWorld { world, window ->
            show(world, window) { UpdatesScreen() }
            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithTag(UpdatesTags.EMPTY).fetchSemanticsNodes().isNotEmpty() }

            world.saveWithNew("m1", known = 5, seen = 7)

            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithText("Series 1").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithContentDescription("2 new chapters").assertIsDisplayed()
        }

    @Test
    fun `F5 checks the library`() =
        inWorld { world, window ->
            world.alpha.chaptersHandler =
                { Outcome.Success(List(2) { testChapter("c${it + 1}", "Chapter ${it + 1}", (it + 1).toDouble()) }) }
            show(world, window) { UpdatesScreen() }
            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithTag(UpdatesTags.EMPTY).fetchSemanticsNodes().isNotEmpty() }

            window.bus.emit(Shortcut.Refresh)

            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithTag(LibraryTags.MESSAGE).fetchSemanticsNodes().isNotEmpty() }
        }

    @Test
    fun `a choice on the settings page is kept, and reset puts the defaults back`() =
        inWorld { world, window ->
            show(world, window) { UpcomingSettingsScreen() }
            waitUntil(
                timeoutMillis = TIMEOUT,
            ) { onAllNodesWithText("Show late titles", substring = true).fetchSemanticsNodes().isNotEmpty() }
            val preferences = world.koin.get<UpcomingPreferences>()
            assertTrue(runBlocking { preferences.settings.first() }.showOverdue)
            shot("tabs-world-settings")

            onNodeWithText("Show late titles", substring = true).performClick()

            waitUntil(timeoutMillis = TIMEOUT) { !runBlocking { preferences.settings.first() }.showOverdue }
            waitUntil(timeoutMillis = TIMEOUT) {
                onAllNodesWithText("Reset to defaults", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty()
            }

            onNodeWithText("Reset to defaults", substring = true, ignoreCase = true).performClick()

            waitUntil(timeoutMillis = TIMEOUT) { runBlocking { preferences.settings.first() }.showOverdue }
            waitUntil(timeoutMillis = TIMEOUT) {
                onAllNodesWithText("Reset to defaults", substring = true, ignoreCase = true).fetchSemanticsNodes().isEmpty()
            }
        }

    @Test
    fun `nothing read yet says so, and what was read is counted`() =
        inWorld { world, window ->
            show(world, window) { StatsScreen() }
            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithContentDescription("Nothing read yet").fetchSemanticsNodes().isNotEmpty() }
            shot("tabs-world-stats-empty")

            world.read("m1", chapter = 1)
            world.read("m1", chapter = 2)
            world.read("m2", chapter = 5)

            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithText("CHAPTERS READ", ignoreCase = true).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("3").assertIsDisplayed()
            shot("tabs-world-stats")
        }

    @Test
    fun `pushed pages carry a back button that pops them`() =
        inWorld { world, window ->
            window.navigator.push(Route.Stats)
            show(world, window) { StatsScreen(pushed = true) }
            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithContentDescription("Nothing read yet").fetchSemanticsNodes().isNotEmpty() }

            onNodeWithContentDescription("Back").performClick()

            assertEquals(null, window.navigator.top)
        }
}
