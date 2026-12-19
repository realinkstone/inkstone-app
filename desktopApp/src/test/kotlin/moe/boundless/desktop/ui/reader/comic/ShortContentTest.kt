package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShortContentTest {
    private fun settings(
        mode: ChapterNavigationMode,
        reading: ComicReadingMode,
    ) = ComicReaderSettings(readingMode = reading, chapterNavigation = ChapterNavigationSettings(mode = mode))

    @Test
    fun `a one page paged chapter can be pulled in Pull Auto Advance and Infinite Scroll`() {
        for (mode in listOf(ChapterNavigationMode.Pull, ChapterNavigationMode.AutoAdvance, ChapterNavigationMode.InfiniteScroll)) {
            assertTrue(ShortContent.overscrolls(settings(mode, ComicReadingMode.PagedLtr)), "$mode")
        }
    }

    @Test
    fun `a paged chapter in Buttons keeps the edge effect to content that scrolls`() {
        assertFalse(ShortContent.overscrolls(settings(ChapterNavigationMode.Buttons, ComicReadingMode.PagedRtl)))
        assertFalse(ShortContent.overscrolls(settings(ChapterNavigationMode.Buttons, ComicReadingMode.PagedVertical)))
    }

    @Test
    fun `a strip lets the finger past its ends in every mode`() {
        for (mode in ChapterNavigationMode.entries) {
            assertTrue(ShortContent.overscrolls(settings(mode, ComicReadingMode.LongStrip)), "$mode")
            assertTrue(ShortContent.overscrolls(settings(mode, ComicReadingMode.LongStripWithGaps)), "$mode")
        }
    }
}
