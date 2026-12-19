package moe.boundless.core.model.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Budgets, the chapter pull, the labels, the paged fit and the small enum rules. */
class ReaderMiscTest {
    @Test
    fun `a standard phone budget is twelve screens`() {
        val budget = ReaderBudgets.Standard.imageCache(1080, 2412, sharper = false)

        assertEquals(1080L * 2412 * 4 * 12, budget.bytes)
        assertNull(budget.count)
    }

    @Test
    fun `the reader disk cache starts at one gigabyte and holds a long chapter`() {
        assertEquals(1_000_000_000L, ReaderBudgets.READING_CACHE_DEFAULT_BYTES)
        // 200 pages of 3 MB is 600 MB: inside the reader's cache, three times the covers cache of ADR 0011.
        assertTrue(200 * 3L * 1_000_000 < ReaderBudgets.READING_CACHE_DEFAULT_BYTES)
        assertTrue(200 * 3L * 1_000_000 > 128L shl 20)
    }

    @Test
    fun `the budget is held to the ceiling and to the floor`() {
        val huge = ReaderBudgets.Standard.imageCache(6000, 6000, sharper = false)
        assertEquals(300L shl 20, huge.bytes)

        val tiny = ReaderBudgets.Light.imageCache(100, 100, sharper = false)
        assertEquals(64L shl 20, tiny.bytes)
    }

    @Test
    fun `sharper pages keep more resident and count them`() {
        val sharper = ReaderBudgets.Standard.imageCache(1080, 2412, sharper = true)

        assertEquals(1080L * 2412 * 4 * 20, sharper.bytes)
        assertEquals(600, sharper.count)
    }

    @Test
    fun `the light tier fetches fewer pages at a time and caps cache ahead`() {
        assertEquals(2, ReaderBudgets.of(PerformanceTier.Light).preloadInFlight)
        assertEquals(12, ReaderBudgets.of(PerformanceTier.Light).cacheAheadCeiling)
        assertEquals(4, ReaderBudgets.of(PerformanceTier.Standard).preloadInFlight)
    }

    @Test
    fun `auto scroll runs from 20 to 600 points per second and a stored speed is held to that`() {
        assertEquals(20.0, ComicReaderSettings.MIN_SCROLL_SPEED)
        assertEquals(600.0, ComicReaderSettings.MAX_SCROLL_SPEED)
        assertEquals(450.0, ComicReaderSettings(autoScrollSpeed = 450.0).normalized().autoScrollSpeed)
        assertEquals(600.0, ComicReaderSettings(autoScrollSpeed = 900.0).normalized().autoScrollSpeed)
        assertEquals(20.0, ComicReaderSettings(autoScrollSpeed = 5.0).normalized().autoScrollSpeed)
    }

    @Test
    fun `cache ahead counts three eight twenty or the rest`() {
        assertEquals(3, CacheAhead.Minimal.count(100))
        assertEquals(8, CacheAhead.Standard.count(100))
        assertEquals(20, CacheAhead.Generous.count(100))
        assertEquals(57, CacheAhead.WholeChapter.count(57))
        assertEquals(2, CacheAhead.Standard.count(2))
        assertEquals(0, CacheAhead.Standard.count(-5))
    }

    @Test
    fun `a pull shows nothing until sixteen and arms at the threshold`() {
        val pull = PullToChange(threshold = 80.0)
        pull.add(10.0)
        assertNull(pull.state)

        pull.add(30.0)
        val state = pull.state!!
        assertEquals(PullDirection.Next, state.direction)
        assertEquals(0.5, state.progress)
        assertEquals(false, state.armed)

        pull.add(40.0)
        assertEquals(true, pull.state!!.armed)
        assertEquals(PullDirection.Next, pull.release())
    }

    @Test
    fun `letting go before the threshold opens nothing and a fired pull stays quiet`() {
        val pull = PullToChange(threshold = 80.0)
        pull.set(50.0)
        assertNull(pull.release())

        pull.set(100.0)
        assertEquals(PullDirection.Next, pull.release())
        pull.set(100.0)
        assertNull(pull.state)
        assertNull(pull.release())

        pull.start()
        pull.set(-90.0)
        assertEquals(PullDirection.Previous, pull.release())
    }

    @Test
    fun `the pull ticks only when enabled on a device that can and under a finger`() {
        assertTrue(PullToChange.ticks(enabled = true, hapticsAvailable = true, touch = true))
        assertEquals(false, PullToChange.ticks(enabled = false, hapticsAvailable = true, touch = true))
        assertEquals(false, PullToChange.ticks(enabled = true, hapticsAvailable = false, touch = true))
        assertEquals(false, PullToChange.ticks(enabled = true, hapticsAvailable = true, touch = false))
    }

    @Test
    fun `a pull toward a missing neighbour does nothing`() {
        val pull = PullToChange(threshold = 80.0)
        pull.canNext = false
        pull.set(200.0)

        assertNull(pull.state)
        assertNull(pull.release())
    }

    @Test
    fun `the hint names the chapter and flips to release once armed`() {
        val pulling = ChapterPullState(PullDirection.Next, 0.4, armed = false)
        val armed = pulling.copy(armed = true)

        assertEquals("Pull for Chapter 31", PullToChange.text(pulling, "Chapter 31"))
        assertEquals("Release for Chapter 31", PullToChange.text(armed, "Chapter 31"))
        assertEquals("Pull for previous chapter", PullToChange.text(pulling.copy(direction = PullDirection.Previous), null))
    }

    @Test
    fun `a chapter reads by its short name else its number`() {
        assertEquals("Prologue", PullToChange.label("Prologue", 0.0, 0))
        assertEquals("Chapter 12.5", PullToChange.label("A very long chapter title that does not fit a hint", 12.5, 3))
        assertEquals("Chapter 4", PullToChange.label("", 0.0, 3))
    }

    @Test
    fun `the information bar labels`() {
        assertEquals("Ch. 3 of 40", ReaderLabels.chapter(2, 40))
        assertEquals("3/40", ReaderLabels.chapterPlace(2, 40))
        assertEquals("Page 5 of 20", ReaderLabels.paged(listOf(4), 20))
        assertEquals("Pages 3-4 of 20", ReaderLabels.paged(listOf(2, 3), 20))
        assertNull(ReaderLabels.paged(emptyList(), 20))
        assertEquals("45%", ReaderLabels.strip(0.449))
        assertEquals("100%", ReaderLabels.strip(3.0))
        assertEquals("3-4", ReaderLabels.cell(listOf(2, 3)))
    }

    @Test
    fun `the battery reads approximate in steps of five where the platform rounds`() {
        assertEquals("~55%", ReaderLabels.battery(55, estimates = true))
        assertEquals("54%", ReaderLabels.battery(54, estimates = true))
        assertEquals("55%", ReaderLabels.battery(55, estimates = false))
        assertEquals("Battery about 55 percent, charging", ReaderLabels.batterySpoken(55, charging = true, estimates = true))
    }

    @Test
    fun `fit width pans a tall page and contains it where panning is off`() {
        val tall = PagedFit.forPaged(ScaleType.FitWidth, aspect = 0.4, cellWidth = 400.0, cellHeight = 800.0, canPan = true, trim = true)
        assertEquals(PageFit.FitWidth, tall.fit)
        assertEquals(1000.0, tall.panHeight)

        val vertical = PagedFit.forPaged(ScaleType.FitWidth, 0.4, 400.0, 800.0, canPan = false, trim = true)
        assertEquals(PageFit.Contain, vertical.fit)
        assertNull(vertical.panHeight)
    }

    @Test
    fun `a page a little too tall is trimmed on a phone and contained on a tablet`() {
        val phone = PagedFit.forPaged(ScaleType.FitWidth, 0.48, 400.0, 800.0, canPan = true, trim = true)
        val tablet = PagedFit.forPaged(ScaleType.FitWidth, 0.48, 400.0, 800.0, canPan = true, trim = false)

        assertEquals(PageFit.FitWidth, phone.fit)
        assertEquals(PageFit.Contain, tablet.fit)
    }

    @Test
    fun `smart fit fits the height of a page that already fits and strips fit the width`() {
        assertEquals(PageFit.FitHeight, PagedFit.forPaged(ScaleType.SmartFit, 1.0, 400.0, 800.0, canPan = true, trim = true).fit)
        assertEquals(PageFit.FitWidth, PagedFit.forLongStrip(ScaleType.SmartFit))
        assertEquals(PageFit.None, PagedFit.forLongStrip(ScaleType.OriginalSize))
        assertEquals(PageFit.Contain, PagedFit.of(ScaleType.FullScreen))
    }

    @Test
    fun `stored names are the Dart names`() {
        assertEquals("pagedLtr", ComicReadingMode.PagedLtr.storedName)
        assertEquals("lShaped", TapZones.LShaped.storedName)
        assertEquals("wavyUnderline", MarkStyle.WavyUnderline.storedName)
        assertEquals(ScaleType.SmartFit, storedEnum("smartFit", ScaleType.FitWidth))
        assertEquals(ScaleType.FitWidth, storedEnum("somethingNew", ScaleType.FitWidth))
        assertEquals(ScaleType.FitWidth, storedEnum(null, ScaleType.FitWidth))
    }

    @Test
    fun `the text pages and fonts`() {
        assertEquals(
            listOf(
                TextBackground.Dark,
                TextBackground.Black,
                TextBackground.Dusk,
                TextBackground.Slate,
                TextBackground.Forest,
                TextBackground.Amber,
                TextBackground.SolarizedDark,
            ),
            TextBackground.darkChoices,
        )
        assertEquals(null, NovelFont.System.family)
        assertEquals("Novel Literata", NovelFont.Serif.family)
        assertTrue(NovelReadingMode.PagedRtl.isRtl && NovelReadingMode.PagedRtl.isPaged)
        assertEquals(ComicReadingMode.LongStripWithGaps.isLongStrip, true)
    }

    @Test
    fun `a comic layout is paged exactly when it is not a strip`() {
        for (mode in ComicReadingMode.entries) assertEquals(!mode.isLongStrip, mode.isPaged, mode.name)
        assertTrue(ComicReadingMode.PagedVertical.isPaged && !ComicReadingMode.PagedVertical.isHorizontalPaged)
    }
}
