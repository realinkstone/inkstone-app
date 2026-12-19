package moe.boundless.desktop.ui.history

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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.core.model.library.libraryKey
import moe.boundless.core.preferences.HistoryPreferences
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.library.ReadingRecorder
import moe.boundless.data.library.RecordResult
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testManga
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
import moe.boundless.desktop.ui.ShortcutBus
import moe.boundless.desktop.ui.WindowsLooks
import moe.boundless.desktop.ui.browse.BrowseWorld
import moe.boundless.desktop.ui.browse.MemoryPreferences
import moe.boundless.desktop.ui.common.LocalClipboardWriter
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Navigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.kmp.ui.BoundlessTheme
import moe.boundless.kmp.ui.panel.AmbientBackdrop
import moe.boundless.kmp.ui.panel.BackdropBehind
import moe.boundless.ui.app.history.HistoryTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val TIMEOUT = 20_000L

/**
 * The History tab over the real graph: the state holder, the reading history, the library, the preferences and two installed sources
 * that answer from memory are the ones of the app, so a test drives the tab the way a person does and then reads what was written.
 */
@OptIn(ExperimentalTestApi::class)
class HistoryFlowTest {
    private class Window(
        val navigator: Navigator = Navigator(),
        val notices: MutableList<String> = mutableListOf(),
        val copied: MutableList<String> = mutableListOf(),
        val asked: MutableList<String> = mutableListOf(),
        val bus: ShortcutBus = ShortcutBus(),
    )

    private fun inWorld(block: ComposeUiTest.(BrowseWorld, Window) -> Unit) =
        runComposeUiTest {
            // The preferences are kept in memory: this tab's own file round trip is tested with the store, and a test of the screen
            // should not fail because Windows held the preferences file for a moment.
            val world = BrowseWorld(preferences = MemoryPreferences())
            try {
                world.koin.get<LookService>().start(LookPlatform.Windows)
                // The source lists six chapters for every title, so an open can resolve the saved chapter against them.
                world.alpha.chaptersHandler =
                    { Outcome.Success(List(6) { testChapter("c${it + 1}", "Chapter ${it + 1}", (it + 1).toDouble()) }) }
                world.alpha.detailsHandler = { Outcome.Success(testManga(it)) }
                block(world, Window())
            } finally {
                world.close()
            }
        }

    private fun ComposeUiTest.show(
        world: BrowseWorld,
        window: Window,
        width: Dp = 1000.dp,
        content: @Composable () -> Unit = { HistoryScreen() },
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
            LocalConfirm provides { title, body, _, onYes ->
                window.asked += "$title $body"
                onYes()
            },
            LocalClipboardWriter provides ClipboardWriter { text -> window.copied.add(text) },
        ) {
            BoundlessTheme(WindowsLooks.Glass) {
                BackdropBehind {
                    Box(Modifier.size(width, 720.dp)) {
                        AmbientBackdrop(Modifier.fillMaxSize())
                        content()
                    }
                }
            }
        }
    }

    /** Writes down that [chapter] of title [id] was read, the way the reader does. */
    private fun BrowseWorld.read(
        id: String,
        chapter: Int,
        progress: Double = 0.4,
        label: String = "Chapter $chapter",
        chapterId: String = "c$chapter",
    ) {
        val result =
            runBlocking {
                koin.get<ReadingRecorder>().record(
                    ReadingSession(
                        series = SeriesRef("alpha", id),
                        chapterId = chapterId,
                        sourceLabel = "Alpha Scans",
                        title = "Series ${id.removePrefix("m")}",
                        chapterLabel = label,
                        chapterIndex = chapter - 1,
                        chapterNumber = chapter.toDouble(),
                        progressFraction = progress,
                        isNovel = false,
                        coverUrl = null,
                        sourceAlwaysIncognito = false,
                    ),
                )
            }
        assertTrue(result is Outcome.Success<*> && result.value == RecordResult.Recorded, "the read is written down: $result")
    }

    private fun BrowseWorld.titlesInHistory(): List<String> =
        runBlocking { koin.get<ReadingHistory>().records.first() }.map { it.series.mangaId }.sorted()

    /** The key History gives the row of title [id]. */
    private fun key(id: String): String = libraryKey(SeriesRef("alpha", id))

    /** A title on a row, and never the text of the search field. */
    private fun row(title: String) = hasText(title) and !hasSetTextAction()

    /** Waits for [title] and scrolls the list to it, as the poster pushes the rows below the window. */
    private fun ComposeUiTest.untilShown(title: String) =
        waitUntil(timeoutMillis = TIMEOUT) {
            runCatching {
                if (onAllNodesWithTag(HistoryTags.LIST).fetchSemanticsNodes().isNotEmpty()) {
                    onNodeWithTag(HistoryTags.LIST).performScrollToNode(row(title))
                }
                onAllNodes(row(title)).fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }

    private fun ComposeUiTest.untilGone(title: String) =
        waitUntil(timeoutMillis = TIMEOUT) { onAllNodes(row(title)).fetchSemanticsNodes().isEmpty() }

    @Test
    fun `a fresh install has nothing read yet`() =
        inWorld { world, window ->
            show(world, window)

            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithTag(HistoryTags.EMPTY).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("The chapters you open land here", substring = true).assertIsDisplayed()
            shot("history-world-empty")
        }

    @Test
    fun `the title read last stands as the poster, the rest sit under Today, and a click opens the chapter`() =
        inWorld { world, window ->
            world.read("m1", chapter = 2)
            world.read("m2", chapter = 5, progress = 0.9)
            show(world, window)

            untilShown("Series 1")
            onNodeWithTag(HistoryTags.FEATURE).assertIsDisplayed()
            onNode(row("Series 2")).assertIsDisplayed()
            onNodeWithText("TODAY", substring = true).assertIsDisplayed()
            shot("history-world-list")

            onNode(row("Series 1")).performClick()

            waitUntil(timeoutMillis = TIMEOUT) { window.navigator.top != null }
            assertEquals(Route.Reader("alpha", "m1", "c2"), window.navigator.top)
        }

    @Test
    fun `Continue moves on from a finished chapter and the poster opens the title page`() =
        inWorld { world, window ->
            world.read("m1", chapter = 2, progress = 0.99)
            show(world, window)
            untilShown("Series 1")

            onNodeWithTag(HistoryTags.CONTINUE).performClick()
            waitUntil(timeoutMillis = TIMEOUT) { window.navigator.top != null }
            assertEquals(Route.Reader("alpha", "m1", "c3"), window.navigator.top)

            window.navigator.pop()
            waitForIdle()
            onNode(row("Series 1")).performClick()
            waitUntil(timeoutMillis = TIMEOUT) { window.navigator.top != null }
            assertEquals(Route.Series("alpha", "m1"), window.navigator.top)
        }

    @Test
    fun `the menu opens the page of the title`() =
        inWorld { world, window ->
            world.read("m1", chapter = 2)
            world.read("m2", chapter = 5)
            show(world, window)
            untilShown("Series 1")

            onNodeWithTag(HistoryTags.row(key("m1"))).performMouseInput { rightClick() }
            onNodeWithText("Open title page").performClick()

            waitUntil(timeoutMillis = TIMEOUT) { window.navigator.top != null }
            assertEquals(Route.Series("alpha", "m1"), window.navigator.top)
        }

    @Test
    fun `the menu copies the title`() =
        inWorld { world, window ->
            world.read("m1", chapter = 2)
            world.read("m2", chapter = 5)
            show(world, window)
            untilShown("Series 1")

            onNodeWithTag(HistoryTags.row(key("m1"))).performMouseInput { rightClick() }
            onNodeWithText("Copy title").performClick()

            assertEquals(listOf("Series 1"), window.copied)
            assertEquals(listOf("Title copied"), window.notices)
        }

    @Test
    fun `removing a title takes it out of the list and of the history, and Undo puts it back`() =
        inWorld { world, window ->
            world.read("m1", chapter = 2)
            world.read("m2", chapter = 5)
            show(world, window)
            untilShown("Series 1")
            assertEquals(listOf("m1", "m2"), world.titlesInHistory())

            onNodeWithTag(HistoryTags.row(key("m1"))).performMouseInput { rightClick() }
            onNodeWithText("Remove title from History").performClick()

            untilGone("Series 1")
            onNodeWithText("1 chapter removed", ignoreCase = true).assertIsDisplayed()
            assertEquals(listOf("m2"), world.titlesInHistory())
            shot("history-world-undo")

            onNodeWithText("Undo", ignoreCase = true).performClick()

            untilShown("Series 1")
            assertEquals(listOf("m1", "m2"), world.titlesInHistory())
        }

    @Test
    fun `Clear everything asks first and then clears with an offer to take it back`() =
        inWorld { world, window ->
            world.read("m1", chapter = 2)
            world.read("m2", chapter = 5)
            show(world, window)
            untilShown("Series 1")

            onNodeWithTag(HistoryTags.OPTIONS_BUTTON).performClick()
            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithText("Everything").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Everything").performScrollTo().performClick()
            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithTag(HistoryTags.CLEAR_CONFIRM).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(listOf("m1", "m2"), world.titlesInHistory())
            onNodeWithTag(HistoryTags.CLEAR_CONFIRM).performClick()

            waitUntil(timeoutMillis = TIMEOUT) { world.titlesInHistory().isEmpty() }
            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithTag(HistoryTags.EMPTY).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("2 chapters removed", ignoreCase = true).assertIsDisplayed()

            onNodeWithText("Undo", ignoreCase = true).performClick()

            untilShown("Series 1")
            assertEquals(listOf("m1", "m2"), world.titlesInHistory())
        }

    @Test
    fun `the search narrows the list and an empty result offers to clear it`() =
        inWorld { world, window ->
            world.read("m1", chapter = 2)
            world.read("m2", chapter = 5)
            show(world, window)
            untilShown("Series 1")

            onNodeWithTag(HistoryTags.SEARCH_BUTTON).performClick()
            onNodeWithTag(HistoryTags.SEARCH_FIELD).performTextInput("Series 2")

            untilGone("Series 1")
            onNode(row("Series 2")).assertIsDisplayed()

            onNodeWithTag(HistoryTags.SEARCH_FIELD).performTextInput(" and more")
            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithTag(HistoryTags.NO_MATCHES).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Clear filters", ignoreCase = true).performClick()

            untilShown("Series 1")
            onNode(row("Series 2")).assertIsDisplayed()
        }

    @Test
    fun `the order picked in Options is saved and the list follows it`() =
        inWorld { world, window ->
            world.read("m1", chapter = 2)
            world.read("m2", chapter = 5)
            show(world, window)
            untilShown("Series 1")

            onNodeWithTag(HistoryTags.OPTIONS_BUTTON).performClick()
            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithText("Title, Z to A").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Title, Z to A").performScrollTo().performClick()

            waitUntil(timeoutMillis = TIMEOUT) {
                runBlocking {
                    world.koin
                        .get<HistoryPreferences>()
                        .settings
                        .first()
                }.sortOrder == HistorySortOrder.TitleDescending
            }
        }

    @Test
    fun `a chapter the source no longer lists becomes a question and the answer opens the reader`() =
        inWorld { world, window ->
            world.read("m2", chapter = 1)
            world.read("m1", chapter = 9, label = "Chapter 99", chapterId = "gone")
            world.read("m2", chapter = 2)
            show(world, window)
            untilShown("Series 1")

            onNode(row("Series 1")).performClick()

            waitUntil(timeoutMillis = TIMEOUT) { onAllNodesWithText("Which chapter?").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(null, window.navigator.top)
            shot("history-world-question")

            onNodeWithText("Chapter 4").performClick()

            waitUntil(timeoutMillis = TIMEOUT) { window.navigator.top != null }
            assertEquals(Route.Reader("alpha", "m1", "c4"), window.navigator.top)
        }

    @Test
    fun `while a page covers the tab a new read waits, and it shows when the page is gone`() =
        inWorld { world, window ->
            world.read("m1", chapter = 2)
            show(world, window)
            untilShown("Series 1")

            window.navigator.push(Route.Series("alpha", "m1"))
            waitForIdle()
            // The holder is stopped while the page covers the tab, so it does not regroup for a row it will not show yet.
            Thread.sleep(SETTLE_MILLIS)
            world.read("m2", chapter = 1)
            Thread.sleep(SETTLE_MILLIS)
            waitForIdle()
            assertFalse(onAllNodes(row("Series 2")).fetchSemanticsNodes().isNotEmpty(), "not drawn while hidden")

            window.navigator.pop()

            untilShown("Series 2")
        }

    private companion object {
        const val SETTLE_MILLIS = 600L
    }
}
