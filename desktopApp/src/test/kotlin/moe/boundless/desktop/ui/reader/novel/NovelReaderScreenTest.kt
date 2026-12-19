package moe.boundless.desktop.ui.reader.novel

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.desktop.reader.WindowsReaderDevice
import moe.boundless.desktop.ui.Themed
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderChapter
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderTitle
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.ReaderKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class NovelReaderScreenTest {
    private val paragraphs = List(40) { "Paragraph $it. The tower stood quiet over the harbor while the lamps came on one by one." }

    private fun state(mode: NovelReadingMode): ReaderUiState =
        ReaderUiState(
            phase = ReaderPhase.Ready,
            kind = ReaderKind.Novel,
            title =
                ReaderTitle(
                    moe.boundless.core.model
                        .SeriesRef("source", "a"),
                    "The Tower Beyond",
                    "Source",
                    null,
                    false,
                    false,
                ),
            chapter =
                ReaderChapter(
                    "c2",
                    "Chapter Two",
                    2.0,
                    1,
                    3,
                    hasPrevious = true,
                    hasNext = true,
                    nextLabel = "Chapter Three",
                    previousLabel = "Chapter One",
                ),
            body =
                ReaderBody.Novel(
                    NovelText(
                        chapterId = "c2",
                        title = "Chapter Two",
                        paragraphs = paragraphs,
                        landing = null,
                        marks = listOf(NovelMark("m", "c2", MarkKind.Highlight, quote = "lamps came on", paragraph = 0)),
                    ),
                ),
            novelSettings = NovelReaderSettings(readingMode = mode),
        )

    @Test
    fun `a scrolling chapter shows its title and text and the bar sends the chapter step`() =
        runComposeUiTest {
            val sent = mutableListOf<ReaderEvent>()
            setContent { Themed { NovelReaderScreen(state(NovelReadingMode.Scroll), WindowsReaderDevice, false, {}, { sent += it }) } }
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Paragraph 0.", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Paragraph 0.", substring = true).assertIsDisplayed()
            onNodeWithContentDescription("Next chapter").performClick()
            assertTrue(ReaderEvent.NextChapter in sent)
            onNodeWithText("FIND", ignoreCase = true).performClick()
            assertTrue(ReaderEvent.OpenFind in sent)
        }

    @Test
    fun `a paged chapter is cut into pages and numbered`() =
        runComposeUiTest {
            val sent = mutableListOf<ReaderEvent>()
            setContent { Themed { NovelReaderScreen(state(NovelReadingMode.PagedLtr), WindowsReaderDevice, false, {}, { sent += it }) } }
            waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText("Page 1 of", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            val first = sent.filterIsInstance<ReaderEvent.NovelViewport>().firstOrNull()
            assertEquals(0, first?.page)
            assertTrue((first?.pageCount ?: 0) > 1)
        }

    @Test
    fun `the look follows the page choice`() {
        val dark =
            NovelLook.of(
                NovelReaderSettings(textBackground = moe.boundless.core.model.reader.TextBackground.Black),
                appIsDark = false,
            )
        assertEquals(androidx.compose.ui.graphics.Color.Black, dark.page)
    }
}
