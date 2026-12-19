package moe.boundless.feature.reader

import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.feature.reader.rules.ReaderKind
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** When the reader runs on into the next chapter by itself, so its dock drops the chapter buttons. */
class FlowsAcrossChaptersTest {
    private val infinite = ChapterNavigationSettings(mode = ChapterNavigationMode.InfiniteScroll)

    private fun comic(
        mode: ComicReadingMode,
        navigation: ChapterNavigationSettings = infinite,
    ) = ReaderUiState(
        kind = ReaderKind.Comic,
        comicSettings = ComicReaderSettings(readingMode = mode, chapterNavigation = navigation),
    )

    private fun novel(
        mode: NovelReadingMode,
        navigation: ChapterNavigationSettings = infinite,
    ) = ReaderUiState(
        kind = ReaderKind.Novel,
        comicSettings = ComicReaderSettings(chapterNavigation = navigation),
        novelSettings = NovelReaderSettings(readingMode = mode),
    )

    @Test
    fun `a long strip in infinite scroll flows and a paged comic does not`() {
        assertTrue(comic(ComicReadingMode.LongStrip).flowsAcrossChapters)
        assertTrue(comic(ComicReadingMode.LongStripWithGaps).flowsAcrossChapters)
        assertFalse(comic(ComicReadingMode.PagedLtr).flowsAcrossChapters)
        assertFalse(comic(ComicReadingMode.PagedVertical).flowsAcrossChapters)
    }

    @Test
    fun `a scrolling novel in infinite scroll flows and a paged one does not`() {
        assertTrue(novel(NovelReadingMode.Scroll).flowsAcrossChapters)
        assertFalse(novel(NovelReadingMode.PagedLtr).flowsAcrossChapters)
    }

    @Test
    fun `the other chapter navigations keep the buttons`() {
        for (mode in ChapterNavigationMode.entries.filter { it != ChapterNavigationMode.InfiniteScroll }) {
            assertFalse(comic(ComicReadingMode.LongStrip, ChapterNavigationSettings(mode = mode)).flowsAcrossChapters, "$mode")
            assertFalse(novel(NovelReadingMode.Scroll, ChapterNavigationSettings(mode = mode)).flowsAcrossChapters, "$mode")
        }
        assertFalse(ReaderUiState().flowsAcrossChapters)
    }
}
