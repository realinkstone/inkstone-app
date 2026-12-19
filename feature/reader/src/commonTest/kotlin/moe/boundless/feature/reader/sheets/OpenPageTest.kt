package moe.boundless.feature.reader.sheets

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderChapter
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.sheets.pages.OpenPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private fun comicState(
    pages: Int,
    mode: ComicReadingMode,
    progress: ReaderProgress = ReaderProgress(),
    landing: ReaderLanding? = null,
    chapters: List<String> = listOf("c1"),
): ReaderUiState =
    ReaderUiState(
        chapter = ReaderChapter("c1", "Chapter 1", 1.0, 0, 1, hasPrevious = false, hasNext = false, nextLabel = null, previousLabel = null),
        body =
            ReaderBody.Comic(
                ComicBook(
                    chapters.map { id ->
                        ComicChapter(id, id, 1.0, List(pages) { ImageRef("https://x/$it.jpg") }, endsSeries = false, nextLabel = null)
                    },
                    landing,
                ),
            ),
        progress = progress,
        comicSettings = ComicReaderSettings(readingMode = mode),
    )

/** The page being read, which the Pages tab marks and the jump dialog starts from. */
class OpenPageTest {
    @Test
    fun `a paged comic names the page the reader reported`() {
        val state = comicState(10, ComicReadingMode.PagedLtr, ReaderProgress(fraction = 0.4, page = 4, pageCount = 10, cellCount = 10))

        assertEquals(4, OpenPage.of(state, "c1"))
    }

    @Test
    fun `a paged comic that has reported nothing is on its first page`() {
        assertEquals(0, OpenPage.of(comicState(10, ComicReadingMode.PagedRtl), "c1"))
    }

    @Test
    fun `a landing not yet placed is the page about to show`() {
        val state =
            comicState(
                10,
                ComicReadingMode.PagedLtr,
                ReaderProgress(fraction = 0.0, page = 1, pageCount = 10, cellCount = 10),
                landing = ReaderLanding(1, "c1", page = 7, fraction = null),
            )

        assertEquals(7, OpenPage.of(state, "c1"))
    }

    @Test
    fun `a landing for another chapter is ignored`() {
        val state = comicState(10, ComicReadingMode.PagedLtr, landing = ReaderLanding(1, "other", page = 7, fraction = null))

        assertEquals(0, OpenPage.of(state, "c1"))
    }

    @Test
    fun `a page past the end is held inside the chapter`() {
        val state = comicState(5, ComicReadingMode.PagedLtr, ReaderProgress(page = 40, pageCount = 5, cellCount = 5))

        assertEquals(4, OpenPage.of(state, "c1"))
    }

    @Test
    fun `a strip names the page from its share`() {
        assertEquals(0, OpenPage.of(comicState(10, ComicReadingMode.LongStrip, ReaderProgress(fraction = 0.0)), "c1"))
        assertEquals(5, OpenPage.of(comicState(10, ComicReadingMode.LongStrip, ReaderProgress(fraction = 0.5)), "c1"))
        assertEquals(9, OpenPage.of(comicState(10, ComicReadingMode.LongStripWithGaps, ReaderProgress(fraction = 1.0)), "c1"))
    }

    @Test
    fun `a strip that has not landed yet is where its landing is`() {
        val state = comicState(10, ComicReadingMode.LongStrip, landing = ReaderLanding(1, "c1", page = null, fraction = 0.8))

        assertEquals(8, OpenPage.of(state, "c1"))
    }

    @Test
    fun `a stitched strip names no page`() {
        val state = comicState(10, ComicReadingMode.LongStrip, ReaderProgress(fraction = 0.5), chapters = listOf("c1", "c2"))

        assertNull(OpenPage.of(state, "c1"))
    }

    @Test
    fun `only the chapter on screen has an open page`() {
        val state = comicState(10, ComicReadingMode.PagedLtr, ReaderProgress(page = 4, pageCount = 10, cellCount = 10))

        assertNull(OpenPage.of(state, "c2"))
    }

    @Test
    fun `a chapter with no pages has none`() {
        assertNull(OpenPage.of(comicState(0, ComicReadingMode.PagedLtr), "c1"))
    }

    @Test
    fun `a novel has none`() {
        val state =
            comicState(
                1,
                ComicReadingMode.PagedLtr,
            ).copy(body = ReaderBody.Novel(NovelText("c1", "One", listOf("text"), null, emptyList())))

        assertNull(OpenPage.of(state, "c1"))
    }

    @Test
    fun `nothing on screen has none`() {
        assertNull(OpenPage.of(ReaderUiState(), "c1"))
    }
}
