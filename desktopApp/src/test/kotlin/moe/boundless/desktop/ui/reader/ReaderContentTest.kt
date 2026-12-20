package moe.boundless.desktop.ui.reader

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.desktop.reader.WindowsReaderDevice
import moe.boundless.desktop.ui.LocalDesktopPaths
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.Themed
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.reader.ChapterSheetRow
import moe.boundless.feature.reader.ChapterSheetState
import moe.boundless.feature.reader.IncognitoAsk
import moe.boundless.feature.reader.IncognitoChoice
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.translation.TranslationPrompt
import moe.boundless.ui.app.reader.ChapterSheetTags
import moe.boundless.ui.app.reader.PageSheetTags
import moe.boundless.ui.app.reader.ReaderOverlayTags
import moe.boundless.ui.app.reader.ReaderStateTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ReaderContentTest {
    private class Shown(
        val events: MutableList<ReaderEvent>,
        private val update: (ReaderUiState) -> Unit,
    ) {
        fun state(next: ReaderUiState) = update(next)
    }

    private fun ComposeUiTest.show(
        world: ComicWorld,
        first: ReaderUiState,
    ): Shown {
        val events = mutableListOf<ReaderEvent>()
        var state by mutableStateOf(first)
        setContent {
            Themed {
                CompositionLocalProvider(LocalKoin provides world.koin, LocalDesktopPaths provides world.paths) {
                    ReaderContent(
                        state,
                        WindowsReaderDevice,
                        fullscreen = false,
                        onFullscreen = { events += ReaderEvent.ToggleChrome },
                        onEvent = { events += it },
                    )
                }
            }
        }
        return Shown(events) { state = it }
    }

    private fun ComicWorld.ready(
        mode: ComicReadingMode = ComicReadingMode.LongStrip,
        chromeVisible: Boolean = true,
        progress: ReaderProgress = ReaderProgress(fraction = 0.4),
    ): ReaderUiState =
        ChromeFixtures.comic(mode = mode, chromeVisible = chromeVisible, progress = progress).let { base ->
            base.copy(
                body = ReaderBody.Comic(book()),
                comicSettings = base.comicSettings.copy(dualPageSpread = moe.boundless.core.model.reader.DualPageSpread.Off),
            )
        }

    private fun rows(count: Int = 5): List<ChapterSheetRow> =
        (0 until count).map { index ->
            ChapterSheetRow(
                chapterId = "c$index",
                label = "Chapter ${index + 1}",
                numberText = "${index + 1}",
                isRead = index < 2,
                isCurrent = index == 2,
                lockedCountdown = if (index == 4) "5h 3m" else null,
                scanlator = "Alpha Scans",
                timeEpochMillis = null,
            )
        }

    @Test
    fun `opening has a way out`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, ReaderUiState(phase = ReaderPhase.Opening, title = ChromeFixtures.title()))
                waitForIdle()
                shot("reader-opening")

                onNodeWithTag(ReaderStateTags.OPENING).assertIsDisplayed()
                // Inkstone's controls keep their Close disc while the chapter opens.
                onNodeWithContentDescription("Close").performClick()

                assertEquals(ReaderEvent.Close, screen.events.last())
            }
        }

    @Test
    fun `a title that failed to open offers Retry`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val error = ScreenError("The source did not answer.", ErrorKind.Network)
                val screen = show(world, ReaderUiState(phase = ReaderPhase.Failed, error = error))

                onNodeWithTag(ReaderStateTags.FAILED).assertIsDisplayed()
                onNodeWithTag(ReaderStateTags.RETRY).performClick()

                assertTrue(ReaderEvent.Retry in screen.events)
            }
        }

    @Test
    fun `a chapter the source dropped leads to the series`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, ReaderUiState(phase = ReaderPhase.ChapterMissing))

                onNodeWithTag(ReaderStateTags.OPEN_SERIES).performClick()

                assertTrue(ReaderEvent.OpenSeries in screen.events)
            }
        }

    @Test
    fun `a blocked title and a missing source have their own screens`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, ReaderUiState(phase = ReaderPhase.Blocked))
                onNodeWithTag(ReaderStateTags.BLOCKED).assertIsDisplayed()

                screen.state(ReaderUiState(phase = ReaderPhase.SourceUnavailable))
                onNodeWithTag(ReaderStateTags.UNAVAILABLE).assertIsDisplayed()
            }
        }

    @Test
    fun `an early access chapter counts down`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val soon = System.currentTimeMillis() + 3_600_000L
                show(world, ChromeFixtures.comic().copy(body = ReaderBody.Locked(soon)))

                onNodeWithTag(ReaderStateTags.LOCKED).assertIsDisplayed()
            }
        }

    @Test
    fun `hidden controls leave the pages alone`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.ready(chromeVisible = false))
                waitForIdle()
                shot("reader-chrome-hidden")

                assertTrue(screen.events.none { it == ReaderEvent.NextChapter })
            }
        }

    @Test
    fun `F11 is the window's and the reader does not take it a second time`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.ready())
                waitForIdle()

                onNodeWithContentDescription("Comic pages").performKeyInput { pressKey(Key.F11) }

                // onFullscreen stands for ToggleChrome here: the key reaches the window's shortcut and nothing in the reader.
                assertTrue(ReaderEvent.ToggleChrome !in screen.events)
            }
        }

    @Test
    fun `the chapter sheet lists the chapters and opens one`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val sheet = ReaderSheet.Chapters(ChapterSheetState(rows = rows(), currentRow = 2, latestChapterId = "c4"))
                val screen = show(world, world.ready().copy(sheet = sheet))

                onNodeWithTag(ChapterSheetTags.row("c3")).performClick()

                assertTrue(ReaderEvent.OpenChapterOf("c3") in screen.events)
                shot("reader-chapters")
            }
        }

    @Test
    fun `the jump dialog sends the page that was typed`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.ready().copy(sheet = ReaderSheet.JumpToPage(pageCount = 6, current = 1)))

                // The field opens on the current page, so the typed page replaces it.
                onNodeWithTag(PageSheetTags.JUMP_FIELD).performTextReplacement("4")
                onNodeWithTag(PageSheetTags.JUMP_GO).performClick()

                assertTrue(ReaderEvent.JumpToPage(3) in screen.events)
            }
        }

    @Test
    fun `the actions of a page offer the chapter and the picture`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.ready().copy(sheet = ReaderSheet.PageActions("c1", 0)))

                onNodeWithTag(PageSheetTags.SAVE).assertIsDisplayed()
                onNodeWithTag(PageSheetTags.RELOAD).performClick()

                assertTrue(ReaderEvent.ReloadChapter in screen.events)
            }
        }

    @Test
    fun `the incognito question has four answers`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, ReaderUiState(phase = ReaderPhase.Opening, incognitoAsk = IncognitoAsk("Mature")))

                onNodeWithTag(ReaderOverlayTags.incognito(IncognitoChoice.Always)).performClick()

                assertTrue(ReaderEvent.AnswerIncognitoAsk(IncognitoChoice.Always) in screen.events)
            }
        }

    @Test
    fun `back closes what is in front first and the reader last`() {
        val open = ChromeFixtures.comic()
        assertEquals(ReaderEvent.Close, backEvent(open))
        assertEquals(ReaderEvent.CloseSheet, backEvent(open.copy(sheet = ReaderSheet.QuickSettings)))
        assertEquals(ReaderEvent.DeclineSelectionOffer, backEvent(open.copy(sheet = ReaderSheet.SelectionOffer)))
        assertEquals(ReaderEvent.AnswerIncognitoAsk(null), backEvent(open.copy(incognitoAsk = IncognitoAsk("Mature"))))
    }

    @Test
    fun `in the full screen escape gives the screen back before it closes the reader`() {
        val open = ChromeFixtures.comic()
        assertTrue(leavesFullscreenFirst(open, fullscreen = true))
        assertTrue(!leavesFullscreenFirst(open, fullscreen = false), "a reader in a window closes at once")
        assertTrue(
            !leavesFullscreenFirst(open.copy(sheet = ReaderSheet.QuickSettings), fullscreen = true),
            "a sheet in front is closed first",
        )
        assertTrue(
            !leavesFullscreenFirst(open.copy(incognitoAsk = IncognitoAsk("Mature")), fullscreen = true),
            "a question in front is answered first",
        )
    }
}
