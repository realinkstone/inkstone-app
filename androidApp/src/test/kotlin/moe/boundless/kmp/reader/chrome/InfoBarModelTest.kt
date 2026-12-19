package moe.boundless.kmp.reader.chrome

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.InfoBarLayout
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.ui.app.reader.ReaderChapterPages
import moe.boundless.ui.app.reader.ReaderInfoLine
import moe.boundless.ui.app.reader.ReaderInfoLines
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ported from the label and segment cases of `reader_info_bar_test.dart`. */
class InfoBarModelTest {
    private val on = ComicReaderSettings(infoBarEnabled = true, fullScreen = true)

    private fun bar(state: ReaderUiState): ReaderInfoLine = assertNotNull(ReaderInfoLines.of(state))

    @Test
    fun `the bar shows only while the controls are hidden`() {
        assertNull(ReaderInfoLines.of(ChromeFixtures.comic(settings = on, chromeVisible = true)))
        assertNotNull(ReaderInfoLines.of(ChromeFixtures.comic(settings = on, chromeVisible = false)))
    }

    @Test
    fun `the bar is absent when its setting is off`() {
        assertNull(ReaderInfoLines.of(ChromeFixtures.comic(settings = on.copy(infoBarEnabled = false), chromeVisible = false)))
    }

    @Test
    fun `the bar is for a comic on screen only`() {
        assertNull(ReaderInfoLines.of(ChromeFixtures.novel(chromeVisible = false)))
        assertNull(ReaderInfoLines.of(ChromeFixtures.comic(settings = on, chromeVisible = false).copy(body = ReaderBody.Loading)))
        assertNull(ReaderInfoLines.of(ChromeFixtures.comic(settings = on, chromeVisible = false).copy(phase = ReaderPhase.Opening)))
    }

    @Test
    fun `the chapter label counts from one`() {
        val model =
            bar(ChromeFixtures.comic(settings = on, chromeVisible = false, chapter = ChromeFixtures.chapter(position = 2, count = 40)))
        assertEquals("Ch. 3 of 40", model.chapterLabel)
        val first =
            bar(ChromeFixtures.comic(settings = on, chromeVisible = false, chapter = ChromeFixtures.chapter(position = 0, count = 12)))
        assertEquals("Ch. 1 of 12", first.chapterLabel)
        val late =
            bar(ChromeFixtures.comic(settings = on, chromeVisible = false, chapter = ChromeFixtures.chapter(position = 3, count = 120)))
        assertEquals("Ch. 4 of 120", late.chapterLabel)
    }

    @Test
    fun `a strip reads as a clamped percent`() {
        fun label(fraction: Double) =
            bar(ChromeFixtures.comic(settings = on, chromeVisible = false, progress = ReaderProgress(fraction = fraction))).progressLabel
        assertEquals("0%", label(0.0))
        assertEquals("46%", label(0.456))
        assertEquals("100%", label(1.4))
        assertEquals("0%", label(-1.0))
    }

    @Test
    fun `a paged comic reads as a page of the total`() {
        val progress = ReaderProgress(fraction = 4.0 / 19, page = 4, pageCount = 20, cellCount = 20)
        val model = bar(ChromeFixtures.comic(ComicReadingMode.PagedLtr, settings = on, chromeVisible = false, progress = progress))
        assertEquals("Page 5 of 20", model.progressLabel)
    }

    @Test
    fun `progress off leaves out the chapter and the place`() {
        val model = bar(ChromeFixtures.comic(settings = on.copy(infoBarShowProgress = false), chromeVisible = false))
        assertNull(model.chapterLabel)
        assertNull(model.progressLabel)
        assertFalse(model.hasPlace)
        assertTrue(model.hasAnything)
    }

    @Test
    fun `clock and battery follow their switches`() {
        val both = bar(ChromeFixtures.comic(settings = on, chromeVisible = false))
        assertTrue(both.showClock)
        assertTrue(both.showBattery)
        val none =
            bar(ChromeFixtures.comic(settings = on.copy(infoBarShowClock = false, infoBarShowBattery = false), chromeVisible = false))
        assertFalse(none.showClock)
        assertFalse(none.showBattery)
        assertTrue(none.hasPlace)
    }

    @Test
    fun `with nothing to show the model has nothing`() {
        val settings = on.copy(infoBarShowProgress = false, infoBarShowClock = false, infoBarShowBattery = false)
        assertFalse(bar(ChromeFixtures.comic(settings = settings, chromeVisible = false)).hasAnything)
    }

    @Test
    fun `the status bar already draws the clock and the battery when full screen is off`() {
        val model = bar(ChromeFixtures.comic(settings = on.copy(fullScreen = false), chromeVisible = false))
        assertFalse(model.showClock)
        assertFalse(model.showBattery)
        assertTrue(model.hasPlace)
    }

    @Test
    fun `the layout and the scrim follow the settings`() {
        val centered = bar(ChromeFixtures.comic(settings = on, chromeVisible = false))
        assertFalse(centered.split)
        assertTrue(centered.transparent)
        val split = on.copy(infoBarLayout = InfoBarLayout.Split, infoBarTransparent = false)
        val model = bar(ChromeFixtures.comic(settings = split, chromeVisible = false))
        assertTrue(model.split)
        assertFalse(model.transparent)
    }

    @Test
    fun `a chapter with no pages leaves the place out`() {
        val state = ChromeFixtures.comic(settings = on, chromeVisible = false, pages = 0)
        assertNull(bar(state).progressLabel)
    }
}
