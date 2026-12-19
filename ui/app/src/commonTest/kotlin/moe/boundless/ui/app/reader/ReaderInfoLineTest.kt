package moe.boundless.ui.app.reader

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.InfoBarLayout
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderChapter
import moe.boundless.feature.reader.ReaderChrome
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.ReaderTitle
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.ReaderKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The label and segment cases of the information line, ported from the desktop's own model. */
class ReaderInfoLineTest {
    private val on = ComicReaderSettings(infoBarEnabled = true, fullScreen = true)

    private fun chapter(
        position: Int = 2,
        count: Int = 10,
    ) = ReaderChapter(
        id = "c$position",
        label = "Chapter ${position + 1}",
        number = position + 1.0,
        position = position,
        count = count,
        hasPrevious = position > 0,
        hasNext = position < count - 1,
        nextLabel = null,
        previousLabel = null,
    )

    private fun comic(
        mode: ComicReadingMode = ComicReadingMode.LongStrip,
        pages: Int = 20,
        progress: ReaderProgress = ReaderProgress(),
        chapter: ReaderChapter = chapter(),
        settings: ComicReaderSettings = on,
        chromeVisible: Boolean = false,
    ): ReaderUiState =
        ReaderUiState(
            phase = ReaderPhase.Ready,
            kind = ReaderKind.Comic,
            title = ReaderTitle(SeriesRef("source", "series"), "A Series", "Source", null, false, false),
            chapter = chapter,
            body =
                ReaderBody.Comic(
                    ComicBook(
                        listOf(
                            ComicChapter(
                                chapter.id,
                                chapter.label,
                                1.0,
                                List(pages) { ImageRef("https://example.com/$it.jpg") },
                                false,
                                null,
                            ),
                        ),
                        null,
                    ),
                ),
            progress = progress,
            chrome = ReaderChrome(chromeVisible),
            comicSettings = settings.copy(readingMode = mode),
        )

    private fun line(state: ReaderUiState): ReaderInfoLine = assertNotNull(ReaderInfoLines.of(state))

    @Test
    fun `the line shows only while the controls are hidden`() {
        assertNull(ReaderInfoLines.of(comic(chromeVisible = true)))
        assertNotNull(ReaderInfoLines.of(comic(chromeVisible = false)))
    }

    @Test
    fun `the line is absent when its setting is off`() {
        assertNull(ReaderInfoLines.of(comic(settings = on.copy(infoBarEnabled = false))))
    }

    @Test
    fun `the line is for a comic on screen only`() {
        val novel =
            comic().copy(
                kind = ReaderKind.Novel,
                body = ReaderBody.Novel(NovelText("c2", "Chapter", listOf("Once."), landing = null, marks = emptyList())),
            )
        assertNull(ReaderInfoLines.of(novel))
        assertNull(ReaderInfoLines.of(comic().copy(body = ReaderBody.Loading)))
        assertNull(ReaderInfoLines.of(comic().copy(phase = ReaderPhase.Opening)))
    }

    @Test
    fun `the chapter label counts from one`() {
        assertEquals("Ch. 3 of 40", line(comic(chapter = chapter(position = 2, count = 40))).chapterLabel)
        assertEquals("Ch. 1 of 12", line(comic(chapter = chapter(position = 0, count = 12))).chapterLabel)
    }

    @Test
    fun `a strip reads as a clamped percent`() {
        fun label(fraction: Double) = line(comic(progress = ReaderProgress(fraction = fraction))).progressLabel
        assertEquals("0%", label(0.0))
        assertEquals("46%", label(0.456))
        assertEquals("100%", label(1.4))
        assertEquals("0%", label(-1.0))
    }

    @Test
    fun `a paged comic reads as a page of the total`() {
        val progress = ReaderProgress(fraction = 4.0 / 19, page = 4, pageCount = 20, cellCount = 20)
        assertEquals("Page 5 of 20", line(comic(ComicReadingMode.PagedLtr, progress = progress)).progressLabel)
    }

    @Test
    fun `progress off leaves out the chapter and the place`() {
        val model = line(comic(settings = on.copy(infoBarShowProgress = false)))
        assertNull(model.chapterLabel)
        assertNull(model.progressLabel)
        assertFalse(model.hasPlace)
        assertTrue(model.hasAnything)
    }

    @Test
    fun `clock and battery follow their switches`() {
        val both = line(comic())
        assertTrue(both.showClock)
        assertTrue(both.showBattery)
        val none = line(comic(settings = on.copy(infoBarShowClock = false, infoBarShowBattery = false)))
        assertFalse(none.showClock)
        assertFalse(none.showBattery)
        assertTrue(none.hasPlace)
    }

    @Test
    fun `the status bar already draws the clock and the battery when full screen is off`() {
        val model = line(comic(settings = on.copy(fullScreen = false)))
        assertFalse(model.showClock)
        assertFalse(model.showBattery)
        assertTrue(model.hasPlace)
    }

    @Test
    fun `the layout and the scrim follow the settings`() {
        val centered = line(comic())
        assertFalse(centered.split)
        assertTrue(centered.transparent)
        val model = line(comic(settings = on.copy(infoBarLayout = InfoBarLayout.Split, infoBarTransparent = false)))
        assertTrue(model.split)
        assertFalse(model.transparent)
    }

    @Test
    fun `a chapter with no pages leaves the place out`() {
        assertNull(line(comic(pages = 0)).progressLabel)
    }
}
