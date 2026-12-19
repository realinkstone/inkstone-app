package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Selection and the long tap of a novel: when text can be selected, and what a hold does when it cannot. */
class NovelLongTapTest {
    private fun NovelRig.playing() {
        scrolled(fraction = 0.3)
        send(ReaderEvent.ToggleAutoScroll)
        assertTrue(state.autoScroll.playing, "auto scroll runs")
    }

    @Test
    fun `the first long tap with selection off opens the offer and remembers it`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)

            tap(0.5, 0.5, longTap = true)

            assertEquals(ReaderSheet.SelectionOffer, state.sheet)
            assertTrue(stored.markSelectionOffered)
        }

    @Test
    fun `a second long tap does not offer again`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)
            tap(0.5, 0.5, longTap = true)
            send(ReaderEvent.CloseSheet)
            host.update { it.copy(sheet = null) }

            tap(0.5, 0.5, longTap = true)

            assertNull(state.sheet)
        }

    @Test
    fun `an offer comes once even when the write that remembers it failed`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)
            fixture.preferences.failWith = IllegalStateException("disk full")
            tap(0.5, 0.5, longTap = true)
            assertEquals(ReaderSheet.SelectionOffer, state.sheet)
            host.update { it.copy(sheet = null) }

            tap(0.5, 0.5, longTap = true)

            assertNull(state.sheet)
        }

    @Test
    fun `an offer made before is not made again in a new reader`() =
        runNovelTest(novel = NovelReaderSettings(markSelectionOffered = true, showActionsOnLongTap = false)) {
            start()
            scrolled(fraction = 0.3)

            tap(0.5, 0.5, longTap = true)

            assertNull(state.sheet)
        }

    @Test
    fun `a long tap on selectable text does nothing`() =
        runNovelTest(novel = NovelReaderSettings(showActionsOnLongTap = true)) {
            start()
            scrolled(fraction = 0.3)

            tap(0.5, 0.5, longTap = true)

            assertNull(state.sheet)
            assertFalse(stored.markSelectionOffered)
        }

    @Test
    fun `a long tap on a Mac does nothing because a mouse selects`() =
        runNovelTest(device = Mac) {
            start()
            scrolled(fraction = 0.3)

            tap(0.5, 0.5, longTap = true)

            assertNull(state.sheet)
            assertFalse(stored.markSelectionOffered)
        }

    @Test
    fun `a long tap stops running auto scroll when text cannot be selected`() =
        runNovelTest(novel = NovelReaderSettings(markSelectionOffered = true, showActionsOnLongTap = false)) {
            start()
            playing()

            tap(0.5, 0.5, longTap = true)

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `a long tap does not stop auto scroll while Tap To Pause owns the stop`() =
        runNovelTest(
            novel = NovelReaderSettings(tapToPauseInsteadOfHold = true, markSelectionOffered = true, showActionsOnLongTap = false),
        ) {
            start()
            playing()

            tap(0.5, 0.5, longTap = true)

            assertTrue(state.autoScroll.playing)
        }

    @Test
    fun `a long tap with Tap To Pause on still makes the offer`() =
        runNovelTest(novel = NovelReaderSettings(tapToPauseInsteadOfHold = true, showActionsOnLongTap = false)) {
            start()
            playing()

            tap(0.5, 0.5, longTap = true)

            assertEquals(ReaderSheet.SelectionOffer, state.sheet)
            assertTrue(state.autoScroll.playing)
        }

    @Test
    fun `a long tap on selectable text leaves auto scroll running`() =
        runNovelTest(novel = NovelReaderSettings(showActionsOnLongTap = true)) {
            start()
            playing()

            tap(0.5, 0.5, longTap = true)

            assertTrue(state.autoScroll.playing)
        }

    @Test
    fun `a tap stops running auto scroll when text is selectable`() =
        runNovelTest(novel = NovelReaderSettings(showActionsOnLongTap = true)) {
            start()
            playing()

            tap(0.5, 0.5)

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `a tap stops running auto scroll when Tap To Pause asks`() =
        runNovelTest(novel = NovelReaderSettings(tapToPauseInsteadOfHold = true, showActionsOnLongTap = false)) {
            start()
            playing()

            tap(0.5, 0.5)

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `a tap on a Mac stops auto scroll because a mouse selects`() =
        runNovelTest(device = Mac) {
            start()
            playing()

            tap(0.5, 0.5)

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `a tap leaves auto scroll running when nothing asks for the stop`() =
        runNovelTest {
            start()
            playing()

            tap(0.5, 0.5)

            assertTrue(state.autoScroll.playing)
        }

    @Test
    fun `a tap that stops auto scroll also toggles the controls as the Flutter tap does`() =
        runNovelTest(novel = NovelReaderSettings(tapToPauseInsteadOfHold = true, showActionsOnLongTap = false)) {
            start()
            playing()
            val visible = state.chrome.visible

            tap(0.5, 0.5)

            assertEquals(!visible, state.chrome.visible)
        }

    @Test
    fun `selection is gated by the setting and the pointer in every combination`() {
        data class Case(
            val setting: Boolean,
            val pointer: Boolean,
            val selectable: Boolean,
        )
        val cases =
            listOf(
                Case(setting = false, pointer = false, selectable = false),
                Case(setting = true, pointer = false, selectable = true),
                Case(setting = false, pointer = true, selectable = true),
                Case(setting = true, pointer = true, selectable = true),
            )
        for (case in cases) {
            val device: ReaderDevice = if (case.pointer) Mac else NovelDevice()
            runNovelTest(novel = NovelReaderSettings(showActionsOnLongTap = case.setting), device = device) {
                start()
                scrolled(fraction = 0.3)

                tap(0.5, 0.5, longTap = true)

                // A long tap is the reader's exactly when text cannot be selected.
                assertEquals(!case.selectable, state.sheet == ReaderSheet.SelectionOffer, "$case")
            }
        }
    }

    @Test
    fun `the answers to the offer are left to the marks controller`() {
        val spy = NovelBehind()
        runNovelTest(between = listOf(spy)) {
            start()
            scrolled(fraction = 0.3)
            tap(0.5, 0.5, longTap = true)

            send(ReaderEvent.AcceptSelectionOffer)
            send(ReaderEvent.DeclineSelectionOffer)

            assertEquals(listOf(ReaderEvent.AcceptSelectionOffer, ReaderEvent.DeclineSelectionOffer), spy.seen)
        }
    }

    @Test
    fun `a write the disk refuses is told and the offer still shows`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)
            fixture.preferences.failWith = IllegalStateException("disk full")

            tap(0.5, 0.5, longTap = true)

            assertEquals(ReaderSheet.SelectionOffer, state.sheet)
            assertEquals(ReadingSettingsViewModel.WRITE_FAILED, state.message?.text)
        }
}
