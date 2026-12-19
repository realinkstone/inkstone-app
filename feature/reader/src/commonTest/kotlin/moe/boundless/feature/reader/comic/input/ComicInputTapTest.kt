package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ReaderTapGrid
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.core.model.reader.TapGridCell
import moe.boundless.core.model.reader.TapZones
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.comic.ComicInputController
import moe.boundless.feature.reader.rules.ReaderKey
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.session.ChromeControl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Taps through the real holder: the zone, the custom grid, the mirroring, the long tap and the secondary click. */
class ComicInputTapTest {
    private val ltr = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr, showActionsOnLongTap = false)

    private enum class Hit { Forward, Back, Chrome, Nothing }

    // What one tap did: a page turn either way, the controls toggling, or nothing at all.
    private fun InputRig.hit(
        x: Double,
        y: Double,
    ): Hit {
        val visible = state.chrome.visible
        acknowledge()
        tap(x, y)
        val turn = command as? ReaderCommand.TurnPage
        acknowledge()
        return when {
            turn != null -> if (turn.forward) Hit.Forward else Hit.Back
            state.chrome.visible != visible -> Hit.Chrome
            else -> Hit.Nothing
        }
    }

    private class CountingChrome(
        private val inner: ChromeControl,
    ) : ChromeControl {
        var toggles = 0
        var activity = 0

        override fun toggle() {
            toggles += 1
            inner.toggle()
        }

        override fun activity() {
            activity += 1
            inner.activity()
        }
    }

    @Test
    fun `the default zones turn back on the left forward on the right and toggle the controls between`() =
        runInputTest(ltr) {
            start()
            paged(cell = 2, cellCount = 5)

            assertEquals(Hit.Back, hit(0.1, 0.5))
            assertEquals(Hit.Chrome, hit(0.5, 0.5))
            assertEquals(Hit.Chrome, hit(0.5, 0.5))
            assertEquals(Hit.Forward, hit(0.9, 0.5))
        }

    @Test
    fun `the L shaped zones go back across the top and forward across the bottom`() =
        runInputTest(ltr.copy(tapZones = TapZones.LShaped)) {
            start()
            paged(cell = 2, cellCount = 5)

            assertEquals(Hit.Back, hit(0.1, 0.1))
            assertEquals(Hit.Back, hit(0.9, 0.2))
            assertEquals(Hit.Back, hit(0.1, 0.5))
            assertEquals(Hit.Forward, hit(0.9, 0.5))
            assertEquals(Hit.Forward, hit(0.5, 0.9))
            assertEquals(Hit.Chrome, hit(0.5, 0.5))
        }

    @Test
    fun `the Kindle inspired zones go forward almost everywhere and back on the left`() =
        runInputTest(ltr.copy(tapZones = TapZones.KindleInspired)) {
            start()
            paged(cell = 2, cellCount = 5)

            assertEquals(Hit.Back, hit(0.1, 0.5))
            assertEquals(Hit.Forward, hit(0.5, 0.5))
            assertEquals(Hit.Forward, hit(0.9, 0.9))
            assertEquals(Hit.Chrome, hit(0.5, 0.1))
            assertEquals(Hit.Chrome, hit(0.1, 0.1))
        }

    @Test
    fun `the edges zones go forward on both sides and back along the bottom middle`() =
        runInputTest(ltr.copy(tapZones = TapZones.Edges)) {
            start()
            paged(cell = 2, cellCount = 5)

            assertEquals(Hit.Forward, hit(0.1, 0.5))
            assertEquals(Hit.Forward, hit(0.9, 0.2))
            assertEquals(Hit.Back, hit(0.5, 0.8))
            assertEquals(Hit.Chrome, hit(0.5, 0.5))
        }

    @Test
    fun `the right and left zones keep the middle for the controls`() =
        runInputTest(ltr.copy(tapZones = TapZones.RightAndLeft)) {
            start()
            paged(cell = 2, cellCount = 5)

            assertEquals(Hit.Back, hit(0.1, 0.5))
            assertEquals(Hit.Forward, hit(0.9, 0.5))
            assertEquals(Hit.Chrome, hit(0.5, 0.5))
        }

    @Test
    fun `the disabled zones toggle the controls everywhere`() =
        runInputTest(ltr.copy(tapZones = TapZones.Disabled)) {
            start()
            paged(cell = 2, cellCount = 5)

            assertEquals(Hit.Chrome, hit(0.1, 0.5))
            assertEquals(Hit.Chrome, hit(0.9, 0.5))
            assertEquals(Hit.Chrome, hit(0.5, 0.1))
        }

    @Test
    fun `inverted zones mirror the regions and a right to left layout mirrors them too but not both`() {
        runInputTest(ltr.copy(invertTapZones = true)) {
            start()
            paged(cell = 2, cellCount = 5)
            assertEquals(Hit.Forward, hit(0.1, 0.5))
            assertEquals(Hit.Back, hit(0.9, 0.5))
        }
        runInputTest(ltr.copy(readingMode = ComicReadingMode.PagedRtl)) {
            start()
            paged(cell = 2, cellCount = 5)
            assertEquals(Hit.Forward, hit(0.1, 0.5))
            assertEquals(Hit.Back, hit(0.9, 0.5))
        }
        runInputTest(ltr.copy(readingMode = ComicReadingMode.PagedRtl, invertTapZones = true)) {
            start()
            paged(cell = 2, cellCount = 5)
            assertEquals(Hit.Back, hit(0.1, 0.5))
            assertEquals(Hit.Forward, hit(0.9, 0.5))
        }
    }

    @Test
    fun `inverting an asymmetric layout mirrors the whole layout and not just the labels`() =
        runInputTest(ltr.copy(tapZones = TapZones.Edges, invertTapZones = true)) {
            start()
            paged(cell = 2, cellCount = 5)

            // The back region is the bottom middle third, which mirrors onto itself; both side thirds still go forward.
            assertEquals(Hit.Back, hit(0.5, 0.8))
            assertEquals(Hit.Forward, hit(0.1, 0.5))
            assertEquals(Hit.Forward, hit(0.9, 0.5))
        }

    @Test
    fun `a tap in a long strip scrolls a viewport in the direction of the zone`() =
        runInputTest(ComicReaderSettings(showActionsOnLongTap = false)) {
            start()

            tap(0.9, 0.5)
            assertEquals(ReaderCommand.ScrollViewport(forward = true, fraction = 1.0), command)
            acknowledge()
            tap(0.1, 0.5)
            assertEquals(ReaderCommand.ScrollViewport(forward = false, fraction = 1.0), command)
            acknowledge()
            val visible = state.chrome.visible
            tap(0.5, 0.5)
            assertNull(command)
            assertEquals(!visible, state.chrome.visible)
        }

    @Test
    fun `a custom grid cell runs its own action and a cell left on none does nothing`() {
        val grid = ReaderTapGrid.of(mapOf(TapGridArea.TopCenter to TapGridCell(tap = TapGridAction.NextPage)))
        runInputTest(ltr.copy(customTapGridEnabled = true, tapGrid = grid)) {
            start()
            paged(cell = 1, cellCount = 4)

            assertEquals(Hit.Forward, hit(0.5, 0.1))
            // The old forward zone is a none cell now.
            assertEquals(Hit.Nothing, hit(0.78, 0.5))
        }
    }

    @Test
    fun `a custom grid mirrors for a right to left title`() {
        val grid = ReaderTapGrid.of(mapOf(TapGridArea.MiddleLeft to TapGridCell(tap = TapGridAction.NextPage)))
        runInputTest(ltr.copy(readingMode = ComicReadingMode.PagedRtl, customTapGridEnabled = true, tapGrid = grid)) {
            start()
            paged(cell = 1, cellCount = 4)

            assertEquals(Hit.Nothing, hit(0.1, 0.5))
            assertEquals(Hit.Forward, hit(0.78, 0.5))
        }
    }

    @Test
    fun `a grid cell can change chapter and toggle the controls`() {
        val grid =
            ReaderTapGrid.of(
                mapOf(
                    TapGridArea.TopRight to TapGridCell(tap = TapGridAction.NextChapter),
                    TapGridArea.TopLeft to TapGridCell(tap = TapGridAction.PreviousChapter),
                    TapGridArea.BottomLeft to TapGridCell(tap = TapGridAction.ToggleControls),
                ),
            )
        runInputTest(ltr.copy(customTapGridEnabled = true, tapGrid = grid)) {
            start()
            assertEquals("c2", chapterId)

            tap(0.9, 0.1)
            assertEquals("c3", chapterId)
            tap(0.1, 0.1)
            assertEquals("c2", chapterId)

            val visible = state.chrome.visible
            tap(0.1, 0.9)
            assertEquals(!visible, state.chrome.visible)
        }
    }

    @Test
    fun `a grid next chapter on the last chapter says there is nothing newer`() {
        val grid = ReaderTapGrid.of(mapOf(TapGridArea.TopCenter to TapGridCell(tap = TapGridAction.NextChapter)))
        runInputTest(ltr.copy(customTapGridEnabled = true, tapGrid = grid), opened = ChapterRef(SERIES, "c5")) {
            start()

            tap(0.5, 0.1)

            assertEquals("You're all caught up. No newer chapters yet.", state.toast?.text)
        }
    }

    @Test
    fun `a long tap runs the long action of the grid cell`() {
        val grid = ReaderTapGrid.of(mapOf(TapGridArea.BottomRight to TapGridCell(longTap = TapGridAction.NextPage)))
        runInputTest(ltr.copy(customTapGridEnabled = true, tapGrid = grid)) {
            start()
            paged(cell = 0, cellCount = 4)

            tap(0.9, 0.9, longTap = true)

            assertEquals(ReaderCommand.TurnPage(forward = true, auto = false), command)
        }
    }

    @Test
    fun `a long tap on a menu cell opens the page actions and mirrors for a right to left title`() {
        val grid = ReaderTapGrid.of(mapOf(TapGridArea.MiddleLeft to TapGridCell(longTap = TapGridAction.ShowMenu)))
        runInputTest(ltr.copy(readingMode = ComicReadingMode.PagedRtl, customTapGridEnabled = true, tapGrid = grid)) {
            start()
            paged(cell = 3, cellCount = 5)

            tap(0.1, 0.5, longTap = true)
            assertNull(state.sheet)

            tap(0.78, 0.5, longTap = true)
            assertEquals(ReaderSheet.PageActions("c2", page = 3), state.sheet)
        }
    }

    @Test
    fun `a long tap on a none cell opens nothing even with Show Actions On Long Tap on`() {
        val grid = ReaderTapGrid.of(mapOf(TapGridArea.MiddleCenter to TapGridCell(longTap = TapGridAction.ShowMenu)))
        runInputTest(ltr.copy(showActionsOnLongTap = true, customTapGridEnabled = true, tapGrid = grid)) {
            start()

            tap(0.1, 0.1, longTap = true)

            assertNull(state.sheet)
        }
    }

    @Test
    fun `with the grid off Show Actions On Long Tap opens the page actions and without it nothing opens`() {
        runInputTest(ltr.copy(showActionsOnLongTap = true)) {
            start()
            paged(cell = 1, cellCount = 5)
            tap(0.1, 0.1, longTap = true)
            assertEquals(ReaderSheet.PageActions("c2", page = 1), state.sheet)
        }
        runInputTest(ltr) {
            start()
            tap(0.1, 0.1, longTap = true)
            assertNull(state.sheet)
        }
    }

    @Test
    fun `a long tap on a strip page names the page under the finger`() =
        runInputTest(ComicReaderSettings(showActionsOnLongTap = true)) {
            start()

            tap(0.5, 0.5, longTap = true, chapterId = "c2", page = 3)

            assertEquals(ReaderSheet.PageActions("c2", page = 3), state.sheet)
        }

    @Test
    fun `a long tap stops a running auto scroll and Tap To Pause Instead Of Hold leaves it running`() {
        runInputTest(ComicReaderSettings(showActionsOnLongTap = true)) {
            start()
            send(ReaderEvent.ToggleAutoScroll)
            assertTrue(state.autoScroll.playing)

            tap(0.5, 0.5, longTap = true)

            assertTrue(!state.autoScroll.playing)
            assertNull(state.sheet)
        }
        runInputTest(ComicReaderSettings(tapToPauseInsteadOfHold = true, showActionsOnLongTap = true)) {
            start()
            send(ReaderEvent.ToggleAutoScroll)

            tap(0.5, 0.5, longTap = true)

            assertTrue(state.autoScroll.playing)
            assertNull(state.sheet)
        }
    }

    @Test
    fun `a secondary click opens the page actions with Show Actions On Long Tap off`() {
        runInputTest(ltr) {
            start()
            paged(cell = 2, cellCount = 5)
            tap(0.5, 0.5, secondary = true)
            assertEquals(ReaderSheet.PageActions("c2", page = 2), state.sheet)
        }
        runInputTest(ComicReaderSettings(showActionsOnLongTap = false)) {
            start()
            tap(0.5, 0.5, secondary = true, chapterId = "c2", page = 4)
            assertEquals(ReaderSheet.PageActions("c2", page = 4), state.sheet)
        }
    }

    @Test
    fun `the middle zone and Enter toggle the controls through the host and every tap and key counts as activity`() =
        runInputTest(ltr) {
            start()
            val chrome = CountingChrome(host.chrome)
            host.chrome = chrome

            tap(0.5, 0.5)
            assertEquals(1, chrome.toggles)
            assertTrue(!state.chrome.visible)

            key(ReaderKey.Enter)
            assertEquals(2, chrome.toggles)
            assertTrue(state.chrome.visible)
            assertEquals(2, chrome.activity)

            paged(cell = 2, cellCount = 5)
            tap(0.9, 0.5)
            assertEquals(3, chrome.activity)
            key(ReaderKey.ArrowRight)
            assertEquals(4, chrome.activity)
            assertEquals(2, chrome.toggles)
        }

    @Test
    fun `a tap on a novel is not the comic input's`() =
        runInputTest(ltr) {
            start()
            host.update { it.copy(kind = ReaderKind.Novel) }

            // The comic input is asked directly: with the novel controller filled in, something behind it would never hear the tap.
            assertFalse(ComicInputController(host).handle(ReaderEvent.Tap(0.9, 0.5)))
        }
}
