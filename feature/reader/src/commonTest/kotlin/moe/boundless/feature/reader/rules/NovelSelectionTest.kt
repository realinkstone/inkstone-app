package moe.boundless.feature.reader.rules

import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.feature.reader.platform.ReaderDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Novel selection gating, the long tap and the one time offer, from the prose reader's `_selectable` and `_handleLongPress`. */
class NovelSelectionTest {
    private class Device(
        override val selectsWithPointer: Boolean = false,
    ) : ReaderDevice {
        override val tier: PerformanceTier = PerformanceTier.Standard
        override val isLargeWindow: Boolean = false
        override val supportsEink: Boolean = false
        override val rotationLockIgnored: Boolean = false
    }

    private val phone = Device()
    private val mac = Device(selectsWithPointer = true)

    @Test
    fun `text is selectable only while show actions on long tap is on`() {
        assertFalse(NovelSelection.selectable(NovelReaderSettings(showActionsOnLongTap = false), phone))
        assertTrue(NovelSelection.selectable(NovelReaderSettings(showActionsOnLongTap = true), phone))
    }

    @Test
    fun `a mac selects with the mouse without the setting`() {
        assertTrue(NovelSelection.selectable(NovelReaderSettings(showActionsOnLongTap = false), mac))
    }

    @Test
    fun `a tap stops auto scroll when selection took the long press or the setting asks for a tap`() {
        assertFalse(NovelSelection.tapStopsAutoScroll(NovelReaderSettings(showActionsOnLongTap = false), phone))
        assertTrue(NovelSelection.tapStopsAutoScroll(NovelReaderSettings(showActionsOnLongTap = true), phone))
        assertTrue(
            NovelSelection.tapStopsAutoScroll(NovelReaderSettings(tapToPauseInsteadOfHold = true, showActionsOnLongTap = false), phone),
        )
        assertTrue(NovelSelection.tapStopsAutoScroll(NovelReaderSettings(showActionsOnLongTap = false), mac))
    }

    @Test
    fun `a long tap with selection off stops running auto scroll and offers selection once`() {
        val outcome = NovelSelection.longTap(NovelReaderSettings(showActionsOnLongTap = false), phone, autoScrolling = true)

        assertEquals(NovelLongTap(stopsAutoScroll = true, offersSelection = true), outcome)
    }

    @Test
    fun `a long tap while nothing scrolls only offers`() {
        assertEquals(
            NovelLongTap(false, true),
            NovelSelection.longTap(NovelReaderSettings(showActionsOnLongTap = false), phone, autoScrolling = false),
        )
    }

    @Test
    fun `tap to pause leaves the hold free so a long tap does not stop auto scroll`() {
        val settings = NovelReaderSettings(tapToPauseInsteadOfHold = true, showActionsOnLongTap = false)

        assertEquals(
            NovelLongTap(stopsAutoScroll = false, offersSelection = true),
            NovelSelection.longTap(settings, phone, autoScrolling = true),
        )
    }

    @Test
    fun `the offer is not made again once it was shown`() {
        val settings = NovelReaderSettings(markSelectionOffered = true, showActionsOnLongTap = false)

        assertEquals(
            NovelLongTap(stopsAutoScroll = true, offersSelection = false),
            NovelSelection.longTap(settings, phone, autoScrolling = true),
        )
    }

    @Test
    fun `a long tap on selectable text is the text view's and the reader does nothing`() {
        val on = NovelReaderSettings(showActionsOnLongTap = true)

        assertEquals(NovelLongTap(false, false), NovelSelection.longTap(on, phone, autoScrolling = true))
        assertEquals(
            NovelLongTap(false, false),
            NovelSelection.longTap(NovelReaderSettings(showActionsOnLongTap = false), mac, autoScrolling = true),
        )
    }

    @Test
    fun `Show Actions On Long Tap is on by default for novels and comics`() {
        assertTrue(NovelReaderSettings().showActionsOnLongTap)
        assertTrue(
            moe.boundless.core.model.reader
                .ComicReaderSettings()
                .showActionsOnLongTap,
        )
    }
}
