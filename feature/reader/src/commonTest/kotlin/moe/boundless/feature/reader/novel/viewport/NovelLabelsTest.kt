package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.feature.reader.ReaderChrome
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.ReaderUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The labels of the dock and the status footer, the footer only while the controls are hidden. */
class NovelLabelsTest {
    private val reading = NovelReaderSettings(showReadingStatus = true)

    @Test
    fun `the dock reads the page and the page count while paged`() {
        val progress = ReaderProgress(fraction = 0.2, page = 2, pageCount = 14)

        assertEquals("3", NovelLabels.dockStart(progress, paged = true))
        assertEquals("14", NovelLabels.dockEnd(progress, paged = true))
    }

    @Test
    fun `the dock reads a percent while scrolling and nothing at the end`() {
        val progress = ReaderProgress(fraction = 0.426)

        assertEquals("43%", NovelLabels.dockStart(progress, paged = false))
        assertEquals("", NovelLabels.dockEnd(progress, paged = false))
    }

    @Test
    fun `the dock labels go when the numbers are off`() {
        val progress = ReaderProgress(fraction = 0.426, page = 2, pageCount = 14)

        assertEquals("", NovelLabels.dockStart(progress, paged = true, showNumbers = false))
        assertEquals("", NovelLabels.dockEnd(progress, paged = true, showNumbers = false))
        assertEquals("", NovelLabels.dockStart(progress, paged = false, showNumbers = false))
    }

    @Test
    fun `a paged novel before its first report reads page one of one`() {
        assertEquals("1", NovelLabels.dockStart(ReaderProgress(), paged = true))
        assertEquals("1", NovelLabels.dockEnd(ReaderProgress(), paged = true))
        assertEquals("1 of 1", NovelLabels.position(ReaderProgress(), paged = true))
    }

    @Test
    fun `the footer position is the page of the count or a percent`() {
        assertEquals("3 of 14", NovelLabels.position(ReaderProgress(fraction = 0.2, page = 2, pageCount = 14), paged = true))
        assertEquals("42%", NovelLabels.position(ReaderProgress(fraction = 0.42), paged = false))
        assertEquals("100%", NovelLabels.position(ReaderProgress(fraction = 1.0), paged = false))
    }

    @Test
    fun `the footer shows only while the controls are hidden`() =
        runNovelTest(novel = reading) {
            start()
            scrolled(fraction = 0.42)
            assertTrue(state.chrome.visible)
            assertFalse(NovelLabels.footerVisible(state))

            send(ReaderEvent.ToggleChrome)

            assertFalse(state.chrome.visible)
            assertTrue(NovelLabels.footerVisible(state))
            assertEquals("Chapter 2", NovelLabels.footerChapter(state))
            assertEquals("42%", NovelLabels.footerPosition(state))

            send(ReaderEvent.ToggleChrome)
            assertFalse(NovelLabels.footerVisible(state))
        }

    @Test
    fun `the footer needs Show Reading Status`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.42)
            send(ReaderEvent.ToggleChrome)

            assertFalse(NovelLabels.footerVisible(state))
        }

    @Test
    fun `a paged footer counts pages and follows the page`() =
        runNovelTest(novel = reading.copy(readingMode = PagedNovel.readingMode)) {
            start()
            paged(page = 4, pageCount = 14)
            send(ReaderEvent.ToggleChrome)

            assertEquals("5 of 14", NovelLabels.footerPosition(state))

            paged(page = 5, pageCount = 14)
            assertEquals("6 of 14", NovelLabels.footerPosition(state))
        }

    @Test
    fun `the footer is not shown over an empty chapter or before one is open`() {
        assertFalse(NovelLabels.footerVisible(ReaderUiState(chrome = ReaderChrome(visible = false), novelSettings = reading)))
        runNovelTest(novel = reading, paragraphs = emptyList()) {
            start()
            send(ReaderEvent.ToggleChrome)

            assertFalse(NovelLabels.footerVisible(state))
        }
    }

    @Test
    fun `a comic never shows the novel footer`() {
        val state = ReaderUiState(chrome = ReaderChrome(visible = false), novelSettings = reading)

        assertFalse(NovelLabels.footerVisible(state))
        assertEquals("", NovelLabels.footerChapter(state))
    }
}
