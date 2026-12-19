package moe.boundless.feature.reader.rules

import moe.boundless.core.model.reader.ComicReadingMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The hardware key cases of `reader_keyboard_shortcuts_test` and `installed_source_reader_mac_keys_test`, over the pure map. */
class ReaderKeysTest {
    private fun map(
        mac: Boolean = false,
        mode: ComicReadingMode? = ComicReadingMode.PagedLtr,
        follow: Boolean = false,
        invert: Boolean = false,
        volume: Boolean = false,
    ) = ReaderKeyMap(mac, mode, follow, invert, volume)

    private fun press(
        key: ReaderKey,
        shift: Boolean = false,
        command: Boolean = false,
    ) = KeyPress(key, shift, command)

    @Test
    fun `arrows space and page keys turn pages`() {
        val keys = map()

        assertEquals(KeyAction.NextPage, keys.actionFor(press(ReaderKey.ArrowRight)))
        assertEquals(KeyAction.PreviousPage, keys.actionFor(press(ReaderKey.ArrowLeft)))
        assertEquals(KeyAction.NextPage, keys.actionFor(press(ReaderKey.ArrowDown)))
        assertEquals(KeyAction.PreviousPage, keys.actionFor(press(ReaderKey.ArrowUp)))
        assertEquals(KeyAction.NextPage, keys.actionFor(press(ReaderKey.Space)))
        assertEquals(KeyAction.PreviousPage, keys.actionFor(press(ReaderKey.Space, shift = true)))
        assertEquals(KeyAction.NextPage, keys.actionFor(press(ReaderKey.PageDown)))
        assertEquals(KeyAction.PreviousPage, keys.actionFor(press(ReaderKey.PageUp)))
    }

    @Test
    fun `command with an arrow changes chapter`() {
        val keys = map()

        assertEquals(KeyAction.NextChapter, keys.actionFor(press(ReaderKey.ArrowRight, command = true)))
        assertEquals(KeyAction.PreviousChapter, keys.actionFor(press(ReaderKey.ArrowLeft, command = true)))
        assertEquals(KeyAction.NextChapter, keys.actionFor(press(ReaderKey.ArrowDown, command = true)))
        assertEquals(KeyAction.PreviousChapter, keys.actionFor(press(ReaderKey.ArrowUp, command = true)))
    }

    @Test
    fun `enter toggles the controls and escape closes`() {
        assertEquals(KeyAction.ToggleControls, map().actionFor(press(ReaderKey.Enter)))
        assertEquals(KeyAction.Close, map().actionFor(press(ReaderKey.Escape)))
    }

    @Test
    fun `following the reading direction makes right mean previous in a right to left layout`() {
        val rtl = map(mode = ComicReadingMode.PagedRtl, follow = true)

        assertEquals(KeyAction.PreviousPage, rtl.actionFor(press(ReaderKey.ArrowRight)))
        assertEquals(KeyAction.NextPage, rtl.actionFor(press(ReaderKey.ArrowLeft)))
        assertEquals(KeyAction.NextPage, rtl.actionFor(press(ReaderKey.ArrowDown)))
        assertEquals(KeyAction.NextChapter, rtl.actionFor(press(ReaderKey.ArrowLeft, command = true)))
    }

    @Test
    fun `without following right always means next`() {
        assertEquals(KeyAction.NextPage, map(mode = ComicReadingMode.PagedRtl).actionFor(press(ReaderKey.ArrowRight)))
    }

    @Test
    fun `invert flips every key`() {
        val inverted = map(invert = true)

        assertEquals(KeyAction.PreviousPage, inverted.actionFor(press(ReaderKey.ArrowRight)))
        assertEquals(KeyAction.NextPage, inverted.actionFor(press(ReaderKey.PageUp)))
        assertEquals(KeyAction.PreviousChapter, inverted.actionFor(press(ReaderKey.ArrowDown, command = true)))
    }

    @Test
    fun `the Mac keys exist only on a Mac`() {
        val mac = map(mac = true)
        val other = map(mac = false)

        assertEquals(KeyAction.ZoomIn, mac.actionFor(press(ReaderKey.Plus, command = true)))
        assertEquals(KeyAction.ZoomOut, mac.actionFor(press(ReaderKey.Minus, command = true)))
        assertEquals(KeyAction.ResetZoom, mac.actionFor(press(ReaderKey.Zero, command = true)))
        assertEquals(KeyAction.Close, mac.actionFor(press(ReaderKey.W, command = true)))
        assertEquals(KeyAction.FirstPage, mac.actionFor(press(ReaderKey.Home)))
        assertEquals(KeyAction.LastPage, mac.actionFor(press(ReaderKey.End)))
        assertNull(other.actionFor(press(ReaderKey.Plus, command = true)))
        assertNull(other.actionFor(press(ReaderKey.Home)))
        assertNull(other.actionFor(press(ReaderKey.W, command = true)))
    }

    @Test
    fun `up and down step a line in a long strip on a Mac and a page elsewhere`() {
        val macStrip = map(mac = true, mode = ComicReadingMode.LongStrip)

        assertEquals(KeyAction.LineNext, macStrip.actionFor(press(ReaderKey.ArrowDown)))
        assertEquals(KeyAction.LinePrevious, macStrip.actionFor(press(ReaderKey.ArrowUp)))
        assertEquals(KeyAction.NextPage, map(mac = true, mode = ComicReadingMode.PagedLtr).actionFor(press(ReaderKey.ArrowDown)))
        assertEquals(KeyAction.NextPage, map(mac = false, mode = ComicReadingMode.LongStrip).actionFor(press(ReaderKey.ArrowDown)))
    }

    @Test
    fun `volume keys do nothing until the setting is on`() {
        assertNull(map().actionFor(press(ReaderKey.VolumeDown)))
    }

    @Test
    fun `volume down is forward and a long strip scrolls the configured share of the viewport`() {
        val strip = ReaderKeyMap(false, ComicReadingMode.LongStrip, false, false, volumeKeysPageTurn = true, volumeScrollPercent = 60)

        assertEquals(KeyAction.ScrollViewport(true, 60), strip.actionFor(press(ReaderKey.VolumeDown)))
        assertEquals(KeyAction.ScrollViewport(false, 60), strip.actionFor(press(ReaderKey.VolumeUp)))
        assertEquals(KeyAction.NextPage, map(volume = true).actionFor(press(ReaderKey.VolumeDown)))
        assertEquals(KeyAction.NextPage, map(volume = true, invert = true).actionFor(press(ReaderKey.VolumeUp)))
    }
}
