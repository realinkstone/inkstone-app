package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.ReaderKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Auto scroll of a strip and auto page turn of a paged comic, with the clock the holder runs on. */
class ComicInputAutoPlayTest {
    private val turning =
        ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr, autoPageTurnSeconds = 3)
    private val auto = ReaderCommand.TurnPage(forward = true, auto = true)

    private suspend fun InputRig.setComics(change: (ComicReaderSettings) -> ComicReaderSettings) {
        fixture.preferences.update { it.copy(comics = change(it.comics)) }
        settle()
    }

    // ---- A long strip ----

    @Test
    fun `auto scroll starts a strip at the speed of the settings and the next press stops it`() =
        runInputTest(ComicReaderSettings(autoScrollSpeed = 120.0)) {
            start()

            send(ReaderEvent.ToggleAutoScroll)
            assertEquals(ReaderAutoScroll(playing = true, pointsPerSecond = 120.0), state.autoScroll)

            send(ReaderEvent.ToggleAutoScroll)
            assertEquals(ReaderAutoScroll(), state.autoScroll)
        }

    @Test
    fun `the speed is the settings even while the controls show and the renderer waits for them to hide`() =
        runInputTest(ComicReaderSettings(autoScrollSpeed = 80.0, autoScrollPauseWithChrome = true)) {
            start()

            send(ReaderEvent.ToggleAutoScroll)

            assertTrue(state.chrome.visible)
            assertEquals(ReaderAutoScroll(playing = true, pointsPerSecond = 80.0), state.autoScroll)
        }

    @Test
    fun `a new speed applies while the strip scrolls`() =
        runInputTest(ComicReaderSettings(autoScrollSpeed = 60.0)) {
            start()
            send(ReaderEvent.ToggleAutoScroll)

            setComics { it.copy(autoScrollSpeed = 150.0) }

            assertEquals(ReaderAutoScroll(playing = true, pointsPerSecond = 150.0), state.autoScroll)
        }

    @Test
    fun `a speed from the quick menu is saved and a strip already scrolling follows it`() =
        runInputTest(ComicReaderSettings(autoScrollSpeed = 60.0)) {
            start()
            send(ReaderEvent.ToggleAutoScroll)

            send(ReaderEvent.SetAutoPlaySpeed(140.0))
            settle()

            assertEquals(140.0, fixture.preferences.current.comics.autoScrollSpeed)
            assertEquals(ReaderAutoScroll(playing = true, pointsPerSecond = 140.0), state.autoScroll)
        }

    @Test
    fun `a speed from the quick menu in a paged comic is the seconds between turns`() =
        runInputTest(turning) {
            start()

            send(ReaderEvent.SetAutoPlaySpeed(7.0))
            settle()

            assertEquals(7, fixture.preferences.current.comics.autoPageTurnSeconds)
            assertEquals(60.0, ComicReaderSettings().autoScrollSpeed.let { 60.0 })
        }

    @Test
    fun `auto scroll stops at the end of the strip once its last picture has a frame`() =
        runInputTest(ComicReaderSettings()) {
            start()
            send(ReaderEvent.ToggleAutoScroll)

            strip(offset = 100.0, extent = 1000.0)
            assertTrue(state.autoScroll.playing)

            // The extent is made of placeholders until the last page decodes.
            strip(offset = 1000.0, extent = 1000.0, decoded = false)
            assertTrue(state.autoScroll.playing)

            strip(offset = 999.5, extent = 1000.0, decoded = true)
            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `a strip that fits its viewport starts nothing`() =
        runInputTest(ComicReaderSettings()) {
            start()
            strip(offset = 0.0, extent = 0.0)

            send(ReaderEvent.ToggleAutoScroll)

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `a new chapter ends the scroll of the one before`() =
        runInputTest(ComicReaderSettings()) {
            start()
            strip(offset = 0.0, extent = 1000.0)
            send(ReaderEvent.ToggleAutoScroll)

            send(ReaderEvent.NextChapter)
            strip(offset = 0.0, extent = 900.0)

            assertEquals("c3", chapterId)
            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `the screen going stops the scroll and coming back runs it again`() =
        runInputTest(ComicReaderSettings(autoScrollSpeed = 90.0)) {
            start()
            send(ReaderEvent.ToggleAutoScroll)

            send(ReaderEvent.ScreenStopped)
            assertFalse(state.autoScroll.playing)

            send(ReaderEvent.ScreenStarted)
            assertEquals(ReaderAutoScroll(playing = true, pointsPerSecond = 90.0), state.autoScroll)
        }

    @Test
    fun `a scroll the reader stopped does not run again when the screen comes back`() =
        runInputTest(ComicReaderSettings()) {
            start()
            send(ReaderEvent.ToggleAutoScroll)
            send(ReaderEvent.ToggleAutoScroll)

            send(ReaderEvent.ScreenStopped)
            send(ReaderEvent.ScreenStarted)

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `closing the reader ends it`() =
        runInputTest(ComicReaderSettings()) {
            start()
            send(ReaderEvent.ToggleAutoScroll)

            send(ReaderEvent.Close)

            assertFalse(state.autoScroll.playing)
        }

    // ---- The tap after a stop ----

    @Test
    fun `the tap of the finger that lifts off a stopped auto scroll is ignored for the cooldown`() =
        runInputTest(ComicReaderSettings(postScrollTapCooldown = 0.5)) {
            start()
            send(ReaderEvent.ToggleAutoScroll)
            send(ReaderEvent.ToggleAutoScroll)

            advance(499)
            tap(0.9, 0.5)
            assertNull(command)

            advance(1)
            tap(0.9, 0.5)
            assertEquals(ReaderCommand.ScrollViewport(forward = true, fraction = 1.0), command)
        }

    @Test
    fun `a middle tap inside the cooldown still toggles the controls and turns no page`() =
        runInputTest(ComicReaderSettings(postScrollTapCooldown = 0.5)) {
            start()
            send(ReaderEvent.ToggleAutoScroll)
            send(ReaderEvent.ToggleAutoScroll)
            val before = state.chrome.visible

            tap(0.5, 0.5)

            assertEquals(!before, state.chrome.visible)
            assertNull(command)
        }

    @Test
    fun `a cooldown of nothing ignores no tap and a strip that never auto scrolled has none`() {
        runInputTest(ComicReaderSettings(postScrollTapCooldown = 0.0)) {
            start()
            send(ReaderEvent.ToggleAutoScroll)
            send(ReaderEvent.ToggleAutoScroll)

            tap(0.9, 0.5)

            assertEquals(ReaderCommand.ScrollViewport(forward = true, fraction = 1.0), command)
        }
        runInputTest(ComicReaderSettings()) {
            start()

            tap(0.9, 0.5)

            assertEquals(ReaderCommand.ScrollViewport(forward = true, fraction = 1.0), command)
        }
    }

    @Test
    fun `a paged comic has no cooldown after its auto page turn stops`() =
        runInputTest(turning) {
            start()
            paged(cell = 1, cellCount = 5)
            send(ReaderEvent.ToggleAutoScroll)
            send(ReaderEvent.ToggleAutoScroll)

            tap(0.9, 0.5)

            assertEquals(ReaderCommand.TurnPage(forward = true, auto = false), command)
        }

    // ---- A paged comic ----

    @Test
    fun `auto page turn turns a page every interval and its commands carry the auto flag`() =
        runInputTest(turning) {
            start()
            paged(cell = 0, cellCount = 5)

            send(ReaderEvent.ToggleAutoScroll)
            assertEquals(ReaderAutoScroll(playing = true, pointsPerSecond = 0.0), state.autoScroll)

            advance(2999)
            assertNull(command)
            advance(1)
            assertEquals(auto, command)

            acknowledge()
            paged(cell = 1, cellCount = 5)
            advance(3000)
            assertEquals(auto, command)
        }

    @Test
    fun `a tap or a key turn is not an auto turn`() =
        runInputTest(turning) {
            start()
            paged(cell = 1, cellCount = 5)

            tap(0.9, 0.5)
            assertEquals(ReaderCommand.TurnPage(forward = true, auto = false), command)
            acknowledge()
            key(ReaderKey.ArrowRight)
            assertEquals(ReaderCommand.TurnPage(forward = true, auto = false), command)
        }

    @Test
    fun `a page turned by the reader starts the wait again`() =
        runInputTest(turning) {
            start()
            paged(cell = 0, cellCount = 6)
            send(ReaderEvent.ToggleAutoScroll)

            advance(2000)
            tap(0.9, 0.5)
            acknowledge()
            advance(2000)
            assertNull(command)

            advance(1000)
            assertEquals(auto, command)
        }

    @Test
    fun `a page swiped by the reader starts the wait again`() =
        runInputTest(turning) {
            start()
            paged(cell = 0, cellCount = 6)
            send(ReaderEvent.ToggleAutoScroll)

            advance(2000)
            paged(cell = 1, cellCount = 6)
            advance(2000)
            assertNull(command)

            advance(1000)
            assertEquals(auto, command)
        }

    @Test
    fun `the turn waits while a finger is on the pages and tries again at the next interval`() =
        runInputTest(turning) {
            start()
            paged(cell = 0, cellCount = 5)
            send(ReaderEvent.ToggleAutoScroll)

            send(ReaderEvent.TouchingPages(true))
            advance(3000)
            assertNull(command)

            send(ReaderEvent.TouchingPages(false))
            advance(3000)
            assertEquals(auto, command)
        }

    @Test
    fun `pause with controls holds the turn until the controls hide`() =
        runInputTest(turning.copy(autoPageTurnSeconds = 2, autoScrollPauseWithChrome = true)) {
            start()
            paged(cell = 0, cellCount = 5)
            send(ReaderEvent.ToggleAutoScroll)

            advance(5000)
            assertNull(command)

            // The middle zone hides the controls.
            tap(0.5, 0.5)
            assertFalse(state.chrome.visible)
            advance(2000)
            assertEquals(auto, command)
        }

    @Test
    fun `the last page ends it without opening the next chapter`() =
        runInputTest(turning) {
            start()
            paged(cell = 3, cellCount = 5)
            send(ReaderEvent.ToggleAutoScroll)

            advance(3000)
            assertEquals(auto, command)
            acknowledge()
            paged(cell = 4, cellCount = 5)

            advance(3000)
            assertNull(command)
            assertFalse(state.autoScroll.playing)
            assertEquals("c2", chapterId)

            advance(30_000)
            assertNull(command)
        }

    @Test
    fun `an interval of off starts nothing`() =
        runInputTest(turning.copy(autoPageTurnSeconds = 0)) {
            start()
            paged(cell = 0, cellCount = 5)

            send(ReaderEvent.ToggleAutoScroll)

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `changing the interval while it runs re-times it and turning it off stops it`() =
        runInputTest(turning.copy(autoPageTurnSeconds = 10)) {
            start()
            paged(cell = 0, cellCount = 8)
            send(ReaderEvent.ToggleAutoScroll)

            setComics { it.copy(autoPageTurnSeconds = 2) }
            advance(2000)
            assertEquals(auto, command)
            acknowledge()

            setComics { it.copy(autoPageTurnSeconds = 0) }
            assertFalse(state.autoScroll.playing)
            advance(10_000)
            assertNull(command)
        }

    @Test
    fun `switching to a long strip while it turns pages stops it`() =
        runInputTest(turning) {
            start()
            paged(cell = 0, cellCount = 5)
            send(ReaderEvent.ToggleAutoScroll)
            assertTrue(state.autoScroll.playing)

            setComics { it.copy(readingMode = ComicReadingMode.LongStrip) }

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `the page turn is not run by a reader that is closed`() =
        runInputTest(turning) {
            start()
            paged(cell = 0, cellCount = 5)
            send(ReaderEvent.ToggleAutoScroll)

            send(ReaderEvent.Close)
            advance(30_000)

            assertNull(command)
        }
}
