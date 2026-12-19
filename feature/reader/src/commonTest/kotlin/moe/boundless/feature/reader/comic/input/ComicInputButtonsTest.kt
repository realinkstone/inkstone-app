package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.RotationLock
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderToastIcon
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.comic.ComicInputController
import moe.boundless.feature.reader.platform.DownloadNow
import moe.boundless.feature.reader.platform.DownloadNowResult
import moe.boundless.feature.reader.platform.ReaderSeams
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.rules.WindowPlan
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The floating buttons and the reading mode actions of the top bar. */
class ComicInputButtonsTest {
    private val ltr = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr)

    // ---- Rotate Screen ----

    @Test
    fun `Rotate Screen holds the orientation for the session and the next press frees it`() =
        runInputTest(ComicReaderSettings()) {
            start()

            send(ReaderEvent.RunFloating(ReaderFloatingButton.RotateScreen))
            assertEquals(RotationLock.Portrait, state.sessionRotation)
            assertEquals("Screen rotation locked", state.toast?.text)
            assertEquals(ReaderToastIcon.Rotation, state.toast?.icon)
            assertEquals(RotationLock.Portrait, WindowPlan.of(state, TestDevice())?.orientation)

            send(ReaderEvent.RunFloating(ReaderFloatingButton.RotateScreen))
            assertEquals(RotationLock.Automatic, state.sessionRotation)
            assertEquals("Screen rotation unlocked", state.toast?.text)
            assertEquals(RotationLock.Automatic, WindowPlan.of(state, TestDevice())?.orientation)
        }

    @Test
    fun `Rotate Screen saves nothing`() =
        runInputTest(ComicReaderSettings()) {
            start()

            send(ReaderEvent.RunFloating(ReaderFloatingButton.RotateScreen))
            send(ReaderEvent.RunFloating(ReaderFloatingButton.RotateScreen))

            assertEquals(0, fixture.preferences.writes)
            assertEquals(RotationLock.Automatic, fixture.preferences.current.comics.rotationLock)
        }

    @Test
    fun `a lock in the settings is freed by the first press`() =
        runInputTest(ComicReaderSettings(rotationLock = RotationLock.Landscape)) {
            start()

            send(ReaderEvent.RunFloating(ReaderFloatingButton.RotateScreen))

            assertEquals(RotationLock.Automatic, state.sessionRotation)
            assertEquals("Screen rotation unlocked", state.toast?.text)
        }

    @Test
    fun `Rotate Screen does nothing where an orientation lock means nothing`() =
        runInputTest(ComicReaderSettings(), device = MacDevice) {
            start()

            send(ReaderEvent.RunFloating(ReaderFloatingButton.RotateScreen))

            assertNull(state.sessionRotation)
            assertNull(state.toast)
        }

    // ---- The other buttons ----

    @Test
    fun `the Auto Scroll button starts and stops a strip and needs an interval in a paged comic`() {
        runInputTest(ComicReaderSettings()) {
            start()
            send(ReaderEvent.RunFloating(ReaderFloatingButton.AutoScroll))
            assertTrue(state.autoScroll.playing)
            send(ReaderEvent.RunFloating(ReaderFloatingButton.AutoScroll))
            assertFalse(state.autoScroll.playing)
        }
        runInputTest(ltr) {
            start()
            send(ReaderEvent.RunFloating(ReaderFloatingButton.AutoScroll))
            assertFalse(state.autoScroll.playing)
        }
        runInputTest(ltr.copy(autoPageTurnSeconds = 5)) {
            start()
            send(ReaderEvent.RunFloating(ReaderFloatingButton.AutoScroll))
            assertTrue(state.autoScroll.playing)
        }
    }

    @Test
    fun `Share Page is a seam that changes nothing and stops at the comic input`() {
        val behind = Behind()
        runInputTest(ltr, behind = listOf(behind)) {
            start()
            val before = state

            send(ReaderEvent.RunFloating(ReaderFloatingButton.SharePage))

            assertEquals(before, state)
            assertTrue(behind.seen.isEmpty())
        }
    }

    @Test
    fun `Download Chapter queues the chapter on screen and says so`() =
        runInputTest(ltr) {
            val queued = mutableListOf<String>()
            fixture.seams = ReaderSeams(now = DownloadNow { _, _, _, chapter -> DownloadNowResult.Queued.also { queued += chapter.id } })
            start()

            send(ReaderEvent.RunFloating(ReaderFloatingButton.DownloadChapter))

            assertEquals(listOf("c2"), queued)
            assertEquals("Download queued", state.toast?.text)
            assertEquals(ReaderToastIcon.Download, state.toast?.icon)
        }

    @Test
    fun `Download Chapter says when the chapter is saved already`() =
        runInputTest(ltr) {
            fixture.seams = ReaderSeams(now = DownloadNow { _, _, _, _ -> DownloadNowResult.AlreadySaved })
            start()

            send(ReaderEvent.RunFloating(ReaderFloatingButton.DownloadChapter))

            assertEquals("Already downloaded", state.toast?.text)
        }

    @Test
    fun `Download Chapter with nothing behind it changes nothing`() =
        runInputTest(ltr) {
            start()
            val before = state

            send(ReaderEvent.RunFloating(ReaderFloatingButton.DownloadChapter))

            assertEquals(before, state)
        }

    @Test
    fun `a failed Download Chapter says so`() =
        runInputTest(ltr) {
            fixture.seams = ReaderSeams(now = DownloadNow { _, _, _, _ -> error("disk full") })
            start()

            send(ReaderEvent.RunFloating(ReaderFloatingButton.DownloadChapter))

            assertEquals("Could not queue the download.", state.message?.text)
        }

    @Test
    fun `Jump To Page and Reader Settings are left to the sheets`() =
        runInputTest(ltr) {
            start()

            // The comic input is asked directly: with the sheets filled in, something behind it would never hear these.
            val comic = ComicInputController(host)
            assertFalse(comic.handle(ReaderEvent.RunFloating(ReaderFloatingButton.JumpToPage)))
            assertFalse(comic.handle(ReaderEvent.RunFloating(ReaderFloatingButton.ReaderSettings)))
            assertNull(state.sheet)
        }

    // ---- The reading mode ----

    private suspend fun InputRig.cycleFrom(mode: ComicReadingMode): ComicReadingMode? {
        fixture.preferences.update { it.withReadingModeOverride(SRC, mode) }
        settle()
        send(ReaderEvent.CycleReadingMode)
        return fixture.preferences.current.readingModeOverrides[SRC]
    }

    @Test
    fun `the reading mode cycles strip to paged to vertical and back`() =
        runInputTest(ComicReaderSettings()) {
            start()

            assertEquals(ComicReadingMode.PagedLtr, cycleFrom(ComicReadingMode.LongStrip))
            assertEquals(ComicReadingMode.PagedLtr, cycleFrom(ComicReadingMode.LongStripWithGaps))
            assertEquals(ComicReadingMode.PagedVertical, cycleFrom(ComicReadingMode.PagedLtr))
            assertEquals(ComicReadingMode.PagedVertical, cycleFrom(ComicReadingMode.PagedRtl))
            assertEquals(ComicReadingMode.LongStrip, cycleFrom(ComicReadingMode.PagedVertical))
        }

    @Test
    fun `the cycle writes the source override clears the title one and leaves the default alone`() =
        runInputTest(ComicReaderSettings()) {
            start()
            fixture.preferences.update { it.withTitleReadingModeOverride(SRC, MANGA, ComicReadingMode.PagedRtl) }
            settle()
            assertEquals(ComicReadingMode.PagedRtl, state.comicSettings.readingMode)

            send(ReaderEvent.CycleReadingMode)

            val saved = fixture.preferences.current
            assertEquals(ComicReadingMode.PagedVertical, saved.readingModeOverrides[SRC])
            assertTrue(saved.titleReadingModeOverrides.isEmpty())
            assertEquals(ComicReadingMode.LongStrip, saved.comics.readingMode)
            assertEquals(ComicReadingMode.PagedVertical, state.comicSettings.readingMode)
        }

    @Test
    fun `the direction flips between left to right and right to left for the source`() =
        runInputTest(ltr) {
            start()
            fixture.preferences.update { it.withReadingModeOverride(SRC, ComicReadingMode.PagedLtr) }
            settle()

            send(ReaderEvent.ToggleReadingDirection)
            assertEquals(ComicReadingMode.PagedRtl, fixture.preferences.current.readingModeOverrides[SRC])
            assertEquals(ComicReadingMode.PagedRtl, state.comicSettings.readingMode)

            send(ReaderEvent.ToggleReadingDirection)
            assertEquals(ComicReadingMode.PagedLtr, fixture.preferences.current.readingModeOverrides[SRC])
        }

    @Test
    fun `the direction button does nothing in a strip or a vertical layout`() {
        runInputTest(ComicReaderSettings()) {
            start()
            send(ReaderEvent.ToggleReadingDirection)
            assertEquals(0, fixture.preferences.writes)
        }
        runInputTest(ltr.copy(readingMode = ComicReadingMode.PagedVertical)) {
            start()
            send(ReaderEvent.ToggleReadingDirection)
            assertEquals(0, fixture.preferences.writes)
        }
    }

    @Test
    fun `a refused write says so and changes nothing`() =
        runInputTest(ComicReaderSettings()) {
            start()
            fixture.preferences.failWith = IllegalStateException("the disk is full")

            send(ReaderEvent.CycleReadingMode)

            assertEquals(ReadingSettingsViewModel.WRITE_FAILED, state.message?.text)
            assertTrue(state.message?.isError == true)
            assertEquals(0, fixture.preferences.writes)
        }

    @Test
    fun `the reading mode actions of a novel are the novel controller's`() =
        runInputTest(ltr) {
            start()
            host.update { it.copy(kind = ReaderKind.Novel) }

            // The comic input is asked directly: with the novel controller filled in, something behind it would never hear these.
            val comic = ComicInputController(host)
            assertFalse(comic.handle(ReaderEvent.ToggleReadingDirection))
            assertFalse(comic.handle(ReaderEvent.CycleReadingMode))
            assertEquals(0, fixture.preferences.writes)
        }
}
