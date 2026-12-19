package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.core.model.reader.TapZones
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.novel.viewport.Hit.Back
import moe.boundless.feature.reader.novel.viewport.Hit.Chrome
import moe.boundless.feature.reader.novel.viewport.Hit.Forward
import moe.boundless.feature.reader.novel.viewport.Hit.Nothing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private enum class Hit { Forward, Back, Chrome, Nothing }

/** Taps through the real holder: the zone presets, the custom grid, the mirroring and the chapter edges. */
class NovelTapTest {
    private val left = 0.1
    private val centre = 0.5
    private val right = 0.9

    /** What one tap did: a step either way, the controls toggling, or nothing at all. */
    private fun NovelRig.hit(
        x: Double,
        y: Double,
    ): Hit {
        val visible = state.chrome.visible
        acknowledge()
        tap(x, y)
        val move =
            when (val c = command) {
                is ReaderCommand.TurnPage -> if (c.forward) Forward else Back
                is ReaderCommand.ScrollViewport -> if (c.forward) Forward else Back
                else -> null
            }
        acknowledge()
        return when {
            move != null -> move
            state.chrome.visible != visible -> Chrome
            else -> Nothing
        }
    }

    // Every area off except the middle centre, which toggles the controls, plus [cells].
    private fun grid(cells: Map<TapGridArea, TapGridAction>): List<TapGridAction> =
        TapGridArea.entries.map { area ->
            cells[area] ?: if (area == TapGridArea.MiddleCenter) TapGridAction.ToggleControls else TapGridAction.None
        }

    private fun centreOf(area: TapGridArea): Pair<Double, Double> = Pair((area.ordinal % 3) / 3.0 + 0.1, (area.ordinal / 3) / 3.0 + 0.1)

    @Test
    fun `the default zones scroll back on the left forward on the right and toggle the controls between`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)

            assertEquals(Back, hit(left, 0.5))
            assertEquals(Chrome, hit(centre, 0.5))
            assertEquals(Chrome, hit(centre, 0.5))
            assertEquals(Forward, hit(right, 0.5))
        }

    @Test
    fun `a scrolling step is ninety percent of the viewport`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)

            tap(right, 0.5)

            assertEquals(ReaderCommand.ScrollViewport(forward = true, fraction = 0.9), command)
        }

    @Test
    fun `a paged novel turns a page on the zones`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 3, pageCount = 10)

            tap(right, 0.5)
            assertEquals(ReaderCommand.TurnPage(forward = true, auto = false), command)
            acknowledge()

            tap(left, 0.5)
            assertEquals(ReaderCommand.TurnPage(forward = false, auto = false), command)
        }

    @Test
    fun `the L shaped zones go back across the top and forward across the bottom`() =
        runNovelTest(novel = NovelReaderSettings(tapZones = TapZones.LShaped)) {
            start()
            scrolled(fraction = 0.3)

            assertEquals(Back, hit(centre, 0.1))
            assertEquals(Forward, hit(centre, 0.9))
            assertEquals(Chrome, hit(centre, 0.5))
        }

    @Test
    fun `disabled zones toggle the controls everywhere`() =
        runNovelTest(novel = NovelReaderSettings(tapZones = TapZones.Disabled)) {
            start()
            scrolled(fraction = 0.3)

            assertEquals(Chrome, hit(left, 0.5))
            assertEquals(Chrome, hit(right, 0.5))
            assertEquals(Chrome, hit(centre, 0.1))
        }

    @Test
    fun `right to left mirrors the zones and Invert Tap Zones mirrors them again`() {
        runNovelTest(novel = NovelReaderSettings(readingMode = NovelReadingMode.PagedRtl)) {
            start()
            paged(page = 3, pageCount = 10)
            assertEquals(Forward, hit(left, 0.5))
            assertEquals(Back, hit(right, 0.5))
        }
        runNovelTest(novel = NovelReaderSettings(readingMode = NovelReadingMode.PagedRtl, invertTapZones = true)) {
            start()
            paged(page = 3, pageCount = 10)
            assertEquals(Back, hit(left, 0.5))
            assertEquals(Forward, hit(right, 0.5))
        }
        runNovelTest(novel = NovelReaderSettings(invertTapZones = true)) {
            start()
            scrolled(fraction = 0.3)
            assertEquals(Forward, hit(left, 0.5))
            assertEquals(Back, hit(right, 0.5))
        }
    }

    @Test
    fun `an asymmetric preset mirrors whole`() =
        runNovelTest(novel = NovelReaderSettings(tapZones = TapZones.KindleInspired, invertTapZones = true)) {
            start()
            scrolled(fraction = 0.3)

            // Kindle inspired is back on the left third and forward everywhere else below the top third; inverted, the other way.
            assertEquals(Back, hit(right, 0.8))
            assertEquals(Forward, hit(left, 0.8))
        }

    @Test
    fun `a custom grid cell steps and toggles`() =
        runNovelTest(
            novel =
                NovelReaderSettings(
                    customTapGrid =
                        grid(
                            mapOf(
                                TapGridArea.MiddleRight to TapGridAction.NextPage,
                                TapGridArea.MiddleLeft to TapGridAction.PreviousPage,
                            ),
                        ),
                ),
        ) {
            start()
            scrolled(fraction = 0.3)

            val (rx, ry) = centreOf(TapGridArea.MiddleRight)
            val (lx, ly) = centreOf(TapGridArea.MiddleLeft)
            val (cx, cy) = centreOf(TapGridArea.MiddleCenter)
            assertEquals(Forward, hit(rx, ry))
            assertEquals(Back, hit(lx, ly))
            assertEquals(Chrome, hit(cx, cy))
            val (tx, ty) = centreOf(TapGridArea.TopLeft)
            assertEquals(Nothing, hit(tx, ty))
        }

    @Test
    fun `a custom grid replaces the preset`() =
        runNovelTest(novel = NovelReaderSettings(tapZones = TapZones.DefaultZones, customTapGrid = grid(emptyMap()))) {
            start()
            scrolled(fraction = 0.3)

            assertEquals(Nothing, hit(right, 0.5))
            assertEquals(Nothing, hit(left, 0.5))
        }

    @Test
    fun `a custom grid is mirrored by right to left and cancelled by Invert Tap Zones`() {
        val cells = grid(mapOf(TapGridArea.MiddleLeft to TapGridAction.NextPage))
        val (lx, ly) = centreOf(TapGridArea.MiddleLeft)
        val (rx, ry) = centreOf(TapGridArea.MiddleRight)
        runNovelTest(novel = NovelReaderSettings(customTapGrid = cells, readingMode = NovelReadingMode.PagedRtl)) {
            start()
            paged(page = 3, pageCount = 10)
            assertEquals(Forward, hit(rx, ry))
            assertEquals(Nothing, hit(lx, ly))
        }
        runNovelTest(
            novel = NovelReaderSettings(customTapGrid = cells, readingMode = NovelReadingMode.PagedRtl, invertTapZones = true),
        ) {
            start()
            paged(page = 3, pageCount = 10)
            assertEquals(Forward, hit(lx, ly))
        }
    }

    @Test
    fun `a cell set to Show Menu opens the quick reading settings`() =
        runNovelTest(novel = NovelReaderSettings(customTapGrid = grid(mapOf(TapGridArea.MiddleRight to TapGridAction.ShowMenu)))) {
            start()
            scrolled(fraction = 0.3)

            val (x, y) = centreOf(TapGridArea.MiddleRight)
            tap(x, y)

            assertEquals(ReaderSheet.QuickSettings, state.sheet)
        }

    @Test
    fun `a cell set to Next Chapter opens the next chapter and Previous the one before`() {
        val cells =
            grid(
                mapOf(
                    TapGridArea.MiddleRight to TapGridAction.NextChapter,
                    TapGridArea.MiddleLeft to TapGridAction.PreviousChapter,
                ),
            )
        val (rx, ry) = centreOf(TapGridArea.MiddleRight)
        val (lx, ly) = centreOf(TapGridArea.MiddleLeft)
        runNovelTest(novel = NovelReaderSettings(customTapGrid = cells)) {
            start()
            scrolled(fraction = 0.3)

            tap(rx, ry)
            settle()
            assertEquals("c3", chapterId)
            // A chapter cell opens the top of the chapter, where the Flutter reader's chapter step does.
            assertNull(text.landing)

            scrolled(fraction = 0.1)
            tap(lx, ly)
            settle()
            assertEquals("c2", chapterId)
            assertNull(text.landing)
        }
    }

    @Test
    fun `a chapter cell past either end does nothing and finishes nothing`() {
        val cells =
            grid(
                mapOf(
                    TapGridArea.MiddleRight to TapGridAction.NextChapter,
                    TapGridArea.MiddleLeft to TapGridAction.PreviousChapter,
                ),
            )
        val (rx, ry) = centreOf(TapGridArea.MiddleRight)
        val (lx, ly) = centreOf(TapGridArea.MiddleLeft)
        runNovelTest(novel = NovelReaderSettings(customTapGrid = cells), opened = chapterRef("c5")) {
            start()
            scrolled(fraction = 0.3)

            tap(rx, ry)
            tap(rx, ry)

            assertEquals("c5", chapterId)
            assertNull(state.toast)
            assertEquals(emptyList(), fixture.readMarks.calls.filter { it.startsWith("read ") })
        }
        runNovelTest(novel = NovelReaderSettings(customTapGrid = cells), opened = chapterRef("c1")) {
            start()
            scrolled(fraction = 0.3)

            tap(lx, ly)

            assertEquals("c1", chapterId)
            assertNull(state.toast)
        }
    }

    @Test
    fun `a page zone at the end of the text opens the next chapter`() =
        runNovelTest {
            start()
            scrolled(fraction = 1.0, extent = 1000.0, scrollOffset = 1000.0)

            tap(right, 0.5)
            settle()

            assertEquals("c3", chapterId)
        }

    @Test
    fun `a page zone at the top of the text backs into the end of the chapter before`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.0, extent = 1000.0, scrollOffset = 0.0)

            tap(left, 0.5)
            settle()

            assertEquals("c1", chapterId)
            assertEquals(1.0, assertNotNull(text.landing).fraction)
        }

    @Test
    fun `a page zone on the last page of a paged novel opens the next chapter`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 9, pageCount = 10, fraction = 0.9)

            tap(right, 0.5)
            settle()

            assertEquals("c3", chapterId)
        }

    @Test
    fun `a page zone on the first page of the first chapter does nothing`() =
        runNovelTest(novel = PagedNovel, opened = chapterRef("c1")) {
            start()
            paged(page = 0, pageCount = 10, fraction = 0.0)

            assertEquals(Nothing, hit(left, 0.5))
            assertEquals("c1", chapterId)
        }

    @Test
    fun `a page zone waits for the renderer to report the chapter`() =
        runNovelTest {
            start()

            assertEquals(Nothing, hit(right, 0.5))
            assertEquals(Chrome, hit(centre, 0.5))
        }

    @Test
    fun `every tap counts as activity and the middle zone toggles through the host`() =
        runNovelTest {
            start()
            val chrome = CountingChrome(host.chrome)
            host.chrome = chrome
            scrolled(fraction = 0.3)

            tap(right, 0.5)
            assertEquals(1, chrome.activity)
            assertEquals(0, chrome.toggles)

            tap(centre, 0.5)
            assertEquals(2, chrome.activity)
            assertEquals(1, chrome.toggles)
        }

    @Test
    fun `a right click does nothing`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)
            val visible = state.chrome.visible

            tap(centre, 0.5, secondary = true)
            tap(right, 0.5, secondary = true)

            assertEquals(visible, state.chrome.visible)
            assertNull(command)
            assertNull(state.sheet)
        }

    @Test
    fun `the novel answers a tap so nothing behind it is asked`() {
        val behind = NovelBehind()
        runNovelTest(behind = listOf(behind)) {
            start()
            scrolled(fraction = 0.3)
            tap(right, 0.5)

            assertIs<ReaderCommand.ScrollViewport>(command)
            assertEquals(0, behind.seen.count { it is ReaderEvent.Tap })
        }
    }
}
