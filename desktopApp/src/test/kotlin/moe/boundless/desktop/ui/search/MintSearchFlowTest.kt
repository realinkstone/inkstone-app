package moe.boundless.desktop.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.SearchHandoff
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.preferences.SearchPreferences
import moe.boundless.data.library.LibraryRepository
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
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.ShortcutBus
import moe.boundless.desktop.ui.WindowsLooks
import moe.boundless.desktop.ui.browse.BrowseWorld
import moe.boundless.desktop.ui.common.LocalClipboardWriter
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Navigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.kmp.ui.BoundlessTheme
import moe.boundless.kmp.ui.panel.AmbientBackdrop
import moe.boundless.kmp.ui.panel.BackdropBehind
import moe.boundless.ui.app.search.SearchTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val TIMEOUT = 20_000L
private const val COVER_WAIT_MILLIS = 700L

/**
 * The Search tab over the real graph: the state holder, the installed sources (two that answer from memory), the library and the
 * preferences are the ones of the app, so a test drives the tab the way a person does and then reads what was written.
 */
@OptIn(ExperimentalTestApi::class)
class MintSearchFlowTest {
    private class Window(
        val pages: Navigator = Navigator(),
        val notices: MutableList<String> = mutableListOf(),
        val copied: MutableList<String> = mutableListOf(),
        val bus: ShortcutBus = ShortcutBus(),
    )

    private fun inWorld(block: ComposeUiTest.(BrowseWorld, Window) -> Unit) =
        runSkikoComposeUiTest(Size(1000f, 1900f)) {
            val world = BrowseWorld()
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
        content: @Composable () -> Unit = { SearchScreen() },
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
            LocalNavigator provides window.pages,
            LocalNotices provides { window.notices += it },
            LocalConfirm provides { _, _, _, _ -> },
            LocalClipboardWriter provides ClipboardWriter { text -> window.copied.add(text) },
        ) {
            BoundlessTheme(WindowsLooks.Glass) {
                BackdropBehind {
                    Box(Modifier.size(width, 1800.dp)) {
                        AmbientBackdrop(Modifier.fillMaxSize())
                        content()
                    }
                }
            }
        }
    }

    private fun ComposeUiTest.untilShown(
        text: String,
        timeoutMillis: Long = TIMEOUT,
    ) = waitUntil(timeoutMillis = timeoutMillis) { onAllNodes(cover(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.untilGone(
        text: String,
        timeoutMillis: Long = TIMEOUT,
    ) = waitUntil(timeoutMillis = timeoutMillis) { onAllNodes(cover(text)).fetchSemanticsNodes().isEmpty() }

    /** A title on a cover or in a list, and never the text of the field, which holds the same words the reader typed. */
    private fun cover(text: String) = hasText(text, ignoreCase = true) and !hasSetTextAction()

    /** Types [text] into the field and presses Enter, once the field shows the sources it will ask. */
    private fun ComposeUiTest.search(text: String) {
        waitUntil(timeoutMillis = TIMEOUT) {
            onAllNodes(hasText("Search Alpha Scans and Beta Reader")).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag(SearchTags.FIELD).performTextReplacement(text)
        onNodeWithTag(SearchTags.FIELD).performImeAction()
    }

    @Test
    fun `an opened tab invites the reader to search the installed sources and the cursor is in the field`() =
        inWorld { world, window ->
            show(world, window)

            untilShown("Type a title or author to search Alpha Scans and Beta Reader at once.")
            waitForIdle()
            onNodeWithTag(SearchTags.FIELD).assertIsFocused()
            shot("mint-search-world-idle")
        }

    @Test
    fun `Enter asks every installed source and groups what comes back by source`() =
        inWorld { world, window ->
            show(world, window)

            search("Series 1")

            untilShown("Series 100")
            onNode(cover("Series 101")).assertIsDisplayed()
            onNode(cover("Series 10")).assertIsDisplayed()
            assertTrue(onAllNodesWithText("Alpha Scans").fetchSemanticsNodes().isNotEmpty(), "the block of Alpha Scans")
            assertTrue(onAllNodesWithText("Beta Reader").fetchSemanticsNodes().isNotEmpty(), "the block of Beta Reader")
            // The source's own search is fuzzy: a title that does not hold the words is not a result.
            onAllNodes(cover("Series 2")).assertCountEquals(0)
            assertTrue(world.alpha.searches.all { it.title == "Series 1" })
            assertEquals(1, world.beta.searches.size)
            // The covers come from a loopback server a moment after the titles, so the picture for a person shows them.
            Thread.sleep(COVER_WAIT_MILLIS)
            waitForIdle()
            shot("mint-search-world-results")
        }

    @Test
    fun `a search another page asked for fills the field and runs at once, again for the same words`() =
        inWorld { world, window ->
            show(world, window)
            search("Series 2")
            untilShown("Series 2")
            val handoff = world.koin.get<moe.boundless.core.common.SearchHandoff>()

            handoff.request("Series 3")
            untilShown("Series 3")
            onNodeWithTag(SearchTags.FIELD).assertTextContains("Series 3")
            val before = world.alpha.searches.size

            // The field was not typed in, so the same words asked again are a new search all the same.
            handoff.request("Series 3")
            waitUntil(timeoutMillis = TIMEOUT) { world.alpha.searches.size > before }
            onNodeWithTag(SearchTags.FIELD).assertTextContains("Series 3")
        }

    @Test
    fun `a pause in typing searches by itself`() =
        inWorld { world, window ->
            show(world, window)
            waitUntil(timeoutMillis = TIMEOUT) {
                onAllNodes(hasText("Search Alpha Scans and Beta Reader")).fetchSemanticsNodes().isNotEmpty()
            }

            onNodeWithTag(SearchTags.FIELD).performTextInput("Series 3")

            untilShown("Series 3")
            assertEquals(
                "Series 3",
                world.alpha.searches
                    .last()
                    .title,
            )
        }

    @Test
    fun `a click on a cover pushes the page of the title`() =
        inWorld { world, window ->
            show(world, window)
            search("Series 2")
            untilShown("Series 2")

            onNode(cover("Series 2")).performClick()

            waitUntil(timeoutMillis = TIMEOUT) { window.pages.top != null }
            assertEquals(Route.Series("alpha", "m2"), window.pages.top)
        }

    @Test
    fun `a click on the header of a source pushes its own page`() =
        inWorld { world, window ->
            show(world, window, width = 700.dp)
            search("Series 100")
            untilShown("Beta Reader")
            onNodeWithText("Beta Reader").performClick()

            waitUntil(timeoutMillis = TIMEOUT) { window.pages.top != null }
            assertEquals(Route.SourceBrowse("beta"), window.pages.top)
        }

    @Test
    fun `the menu of a cover saves the title to the library and marks the cover and takes it out again`() =
        inWorld { world, window ->
            show(world, window)
            search("Series 3")
            untilShown("Series 3")
            val library = world.koin.get<LibraryRepository>()
            val series = SeriesRef("alpha", "m3")
            assertEquals(null, runBlocking { library.get(series) })

            onNode(cover("Series 3")).performMouseInput { rightClick() }
            onNodeWithText("Add to library").performClick()

            waitUntil(timeoutMillis = TIMEOUT) { window.notices.isNotEmpty() }
            assertEquals(listOf("Added Series 3 to your library."), window.notices)
            val saved = assertNotNull(runBlocking { library.get(series) })
            assertEquals("Series 3", saved.title)
            assertEquals("Alpha Scans", saved.sourceLabel)
            assertTrue(saved.coverUrl.orEmpty().endsWith("/cover/m3.png"))
            waitUntil(timeoutMillis = TIMEOUT) { onAllNodes(hasText("In library", ignoreCase = true)).fetchSemanticsNodes().isNotEmpty() }

            onNode(cover("Series 3")).performMouseInput { rightClick() }
            onNodeWithText("Remove from library").performClick()
            waitUntil(timeoutMillis = TIMEOUT) { window.notices.size == 2 }
            assertEquals("Removed Series 3 from your library.", window.notices.last())
            assertEquals(null, runBlocking { library.get(series) })
        }

    @Test
    fun `the menu copies the title`() =
        inWorld { world, window ->
            show(world, window)
            search("Series 4")
            untilShown("Series 4")

            onNode(cover("Series 4")).performMouseInput { rightClick() }
            onNodeWithText("Copy title").performClick()

            assertEquals(listOf("Series 4"), window.copied)
            assertEquals(listOf("Title copied"), window.notices)
        }

    @Test
    fun `a source that fails does not hide the others and Retry asks it again`() =
        inWorld { world, window ->
            world.beta.searchHandler = { Outcome.Failure(AppError.Network("Offline.")) }
            show(world, window, width = 700.dp)

            search("Series 1")

            untilShown("Beta Reader is unavailable right now, showing what\u2019s available from the rest.")
            onNode(cover("Series 1")).assertIsDisplayed()
            shot("mint-search-world-failed-source")

            world.beta.searchHandler = { Outcome.Success(SourceSearchPage(listOf(testManga("m100", "Series 100")), null)) }
            onNodeWithTag(SearchTags.NOTICE_RETRY).performClick()

            untilShown("Series 100")
            untilGone("Beta Reader is unavailable right now, showing what\u2019s available from the rest.")
        }

    @Test
    fun `when every source fails the tab says so with the message of the source and Retry searches again`() =
        inWorld { world, window ->
            world.alpha.searchHandler = { Outcome.Failure(AppError.Network("Alpha is offline.")) }
            world.beta.searchHandler = { Outcome.Failure(AppError.Network("Beta is offline.")) }
            show(world, window)

            search("Series 1")

            untilShown("Could not reach any source.")
            onNodeWithText("Alpha is offline.").assertIsDisplayed()
            val before = world.alpha.searches.size

            onNodeWithTag(SearchTags.STATE_ACTION).performClick()

            waitUntil(timeoutMillis = TIMEOUT) { world.alpha.searches.size > before }
        }

    @Test
    fun `a search that finds nothing says nothing matches`() =
        inWorld { world, window ->
            show(world, window)

            search("zzzz")

            untilShown("Nothing in Alpha Scans and Beta Reader matches that search.")
            shot("mint-search-world-no-results")
        }

    @Test
    fun `Cancel while the sources are out stops the search and empties the field`() =
        inWorld { world, window ->
            val gate = CompletableDeferred<Unit>()
            world.alpha.searchHandler = {
                gate.await()
                Outcome.Success(SourceSearchPage(emptyList(), null))
            }
            world.beta.searchHandler = {
                gate.await()
                Outcome.Success(SourceSearchPage(emptyList(), null))
            }
            show(world, window)

            search("Series 1")
            untilShown("Searching Alpha Scans, Beta Reader\u2026")
            onNodeWithTag(SearchTags.SEARCHING_CANCEL).performClick()

            untilShown("Search across your sources")
            gate.complete(Unit)
            waitForIdle()
            onAllNodesWithText("Alpha Scans").assertCountEquals(0)
            onNodeWithTag(SearchTags.RECENT_PANEL).assertIsDisplayed()
        }

    @Test
    fun `the options leave a source out of the search and the search runs again without it`() =
        inWorld { world, window ->
            show(world, window)
            search("Series 1")
            untilShown("Series 100")

            onNodeWithContentDescription("Search options").performClick()
            onNodeWithTag(SearchTags.source("beta")).performScrollTo().performClick()

            untilGone("Series 100")
            val excluded =
                runBlocking {
                    world.koin
                        .get<SearchPreferences>()
                        .settings
                        .first()
                        .excludedSourceIds
                }
            assertEquals(setOf("beta"), excluded)
            onNodeWithTag(SearchTags.SHEET_DONE).performClick()
            onNodeWithContentDescription("Search options, some are on").assertIsDisplayed()
            onNode(cover("Series 1")).assertIsDisplayed()
        }

    @Test
    fun `a search is remembered and offered again when the field is empty`() =
        inWorld { world, window ->
            show(world, window)
            search("Series 5")
            untilShown("Series 5")

            onNodeWithContentDescription("Clear search text").performClick()

            waitUntil(timeoutMillis = TIMEOUT) { onAllNodes(hasTestTag(SearchTags.RECENT_PANEL)).fetchSemanticsNodes().isNotEmpty() }
            onNode(cover("Series 5")).assertIsDisplayed()
            val asked = world.alpha.searches.size

            onNode(cover("Series 5")).performClick()
            waitUntil(timeoutMillis = TIMEOUT) { world.alpha.searches.size > asked }
            onNodeWithTag(SearchTags.FIELD).assertIsDisplayed()
        }

    @Test
    fun `F5 asks every source again`() =
        inWorld { world, window ->
            show(world, window)
            search("Series 6")
            untilShown("Series 6")
            val before = world.alpha.searches.size

            window.bus.emit(Shortcut.Refresh)

            waitUntil(timeoutMillis = TIMEOUT) { world.alpha.searches.size > before }
        }

    @Test
    fun `a link that asks for a search fills the field and searches`() =
        inWorld { world, window ->
            show(world, window)
            untilShown("Type a title or author to search Alpha Scans and Beta Reader at once.")

            world.koin.get<SearchHandoff>().request("Series 7")

            untilShown("Series 7")
            waitUntil(timeoutMillis = TIMEOUT) { world.alpha.searches.any { it.title == "Series 7" } }
            onNode(cover("Series 7")).assertIsDisplayed()
        }

    @Test
    fun `a tab that is left and opened again finds the field and the results as they were`() =
        inWorld { world, window ->
            val shown = mutableStateOf(true)
            show(world, window) { if (shown.value) SearchScreen() }
            search("Series 8")
            untilShown("Series 8")

            shown.value = false
            waitForIdle()
            shown.value = true

            untilShown("Series 8")
            onNode(cover("Series 8")).assertIsDisplayed()
            assertEquals(1, world.alpha.searches.count { it.title == "Series 8" }, "the results were kept, not asked again")
        }

    @Test
    fun `with no source installed the tab says so and leads to Sources`() =
        inWorld { world, window ->
            world.installed.remove("alpha")
            world.installed.remove("beta")
            show(world, window)

            untilShown("No sources installed")
            onNodeWithTag(SearchTags.STATE_ACTION).performClick()

            waitUntil(timeoutMillis = TIMEOUT) { window.pages.top != null }
            assertEquals(Route.Sources(), window.pages.top)
        }
}
