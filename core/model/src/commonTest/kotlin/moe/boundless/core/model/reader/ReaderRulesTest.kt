package moe.boundless.core.model.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Floating buttons, hardware keys, the e-ink flash and the progress cadence, from their Dart tests. */
class ReaderRulesTest {
    private fun context(
        longStrip: Boolean = false,
        rotationLockIgnored: Boolean = false,
        autoPageTurnOn: Boolean = false,
        canDownload: Boolean = true,
    ) = ReaderFloatingContext(longStrip, rotationLockIgnored, autoPageTurnOn, canDownload)

    @Test
    fun `Rotate Screen is hidden where the rotation lock is ignored`() {
        assertTrue(ReaderFloatingButton.RotateScreen.isAvailableIn(context()))
        assertFalse(ReaderFloatingButton.RotateScreen.isAvailableIn(context(rotationLockIgnored = true)))
    }

    @Test
    fun `Jump to Page is hidden in a long strip`() {
        assertTrue(ReaderFloatingButton.JumpToPage.isAvailableIn(context()))
        assertFalse(ReaderFloatingButton.JumpToPage.isAvailableIn(context(longStrip = true)))
    }

    @Test
    fun `Auto Scroll needs a long strip or an auto page turn interval`() {
        assertFalse(ReaderFloatingButton.AutoScroll.isAvailableIn(context()))
        assertTrue(ReaderFloatingButton.AutoScroll.isAvailableIn(context(longStrip = true)))
        assertTrue(ReaderFloatingButton.AutoScroll.isAvailableIn(context(autoPageTurnOn = true)))
    }

    @Test
    fun `Download Chapter is hidden for a local title`() {
        assertFalse(ReaderFloatingButton.DownloadChapter.isAvailableIn(context(canDownload = false)))
    }

    @Test
    fun `visible buttons keep the pick order and drop unavailable ones`() {
        val picks = listOf(ReaderFloatingButton.JumpToPage, ReaderFloatingButton.SharePage, ReaderFloatingButton.AutoScroll)

        assertEquals(
            listOf(ReaderFloatingButton.SharePage, ReaderFloatingButton.AutoScroll),
            visibleFloatingButtons(picks, context(longStrip = true)),
        )
    }

    @Test
    fun `an unlocked screen holds the orientation it is in and any lock frees it`() {
        assertEquals(RotationLock.Portrait, nextSessionRotation(RotationLock.Automatic, portrait = true))
        assertEquals(RotationLock.Landscape, nextSessionRotation(RotationLock.Automatic, portrait = false))
        assertEquals(RotationLock.Automatic, nextSessionRotation(RotationLock.Landscape, portrait = true))
        assertEquals(RotationLock.Automatic, nextSessionRotation(RotationLock.PortraitUp, portrait = false))
    }

    @Test
    fun `picks are appended in order and removed when picked again`() {
        var picks = emptyList<ReaderFloatingButton>()
        picks = toggledFloatingButtons(picks, ReaderFloatingButton.SharePage)
        picks = toggledFloatingButtons(picks, ReaderFloatingButton.AutoScroll)
        assertEquals(listOf(ReaderFloatingButton.SharePage, ReaderFloatingButton.AutoScroll), picks)

        picks = toggledFloatingButtons(picks, ReaderFloatingButton.SharePage)
        assertEquals(listOf(ReaderFloatingButton.AutoScroll), picks)
    }

    @Test
    fun `a fifth pick is refused`() {
        val full = ReaderFloatingButton.entries.take(MAX_FLOATING_BUTTONS)

        assertEquals(full, toggledFloatingButtons(full, ReaderFloatingButton.entries[MAX_FLOATING_BUTTONS]))
    }

    @Test
    fun `stored names are read leniently`() {
        val names = listOf("sharePage", "nonsense", "sharePage", "autoScroll", "jumpToPage", "readerSettings", "rotateScreen")

        assertEquals(
            listOf(
                ReaderFloatingButton.SharePage,
                ReaderFloatingButton.AutoScroll,
                ReaderFloatingButton.JumpToPage,
                ReaderFloatingButton.ReaderSettings,
            ),
            floatingButtonsOfNames(names),
        )
    }

    @Test
    fun `defaults leave every key logical`() {
        assertTrue(resolveKeyForward(logicalForward = true))
        assertFalse(resolveKeyForward(logicalForward = false, horizontal = true))
    }

    @Test
    fun `following the direction in paged RTL makes Right mean previous`() {
        assertFalse(resolveKeyForward(true, horizontal = true, rtl = true, followReadingDirection = true))
        assertTrue(resolveKeyForward(true, horizontal = true, rtl = false, followReadingDirection = true))
    }

    @Test
    fun `vertical keys ignore the reading direction`() {
        assertTrue(resolveKeyForward(true, horizontal = false, rtl = true, followReadingDirection = true))
    }

    @Test
    fun `invert flips every key including the horizontal ones that already flipped`() {
        assertFalse(resolveKeyForward(true, invert = true))
        assertTrue(resolveKeyForward(true, horizontal = true, rtl = true, followReadingDirection = true, invert = true))
    }

    @Test
    fun `every 1 flashes every turn and every 3 flashes on the third sixth and ninth`() {
        val every1 = FlashCounter()
        repeat(4) { assertTrue(every1.turn(true, 1)) }

        val every3 = FlashCounter()
        val flashes = (1..9).map { every3.turn(true, 3) }
        assertEquals(listOf(false, false, true, false, false, true, false, false, true), flashes)
    }

    @Test
    fun `reset starts the cadence over and a disabled turn is not counted`() {
        val counter = FlashCounter()
        counter.turn(true, 3)
        counter.turn(true, 3)
        counter.reset()
        assertFalse(counter.turn(true, 3))

        val idle = FlashCounter()
        repeat(5) { assertFalse(idle.turn(false, 1)) }
        assertTrue(idle.turn(true, 1))
    }

    @Test
    fun `an out of range cadence is clamped`() {
        val counter = FlashCounter()
        assertTrue(counter.turn(true, 0))
        assertEquals(1, EinkRefresh.clampEvery(-4))
        assertEquals(10, EinkRefresh.clampEvery(40))
    }

    @Test
    fun `e-ink mode needs supported hardware and removes the curl and animations only while active`() {
        assertFalse(EinkRefresh.active(einkMode = true, supported = false))
        assertTrue(EinkRefresh.active(einkMode = true, supported = true))
        assertTrue(EinkRefresh.flashEnabled(flashOnPageChange = false, einkActive = true))
        assertFalse(EinkRefresh.curlEnabled(pageCurl = true, einkActive = true))
        assertTrue(EinkRefresh.curlEnabled(pageCurl = true, einkActive = false))
        assertFalse(EinkRefresh.animateEnabled(animate = true, einkActive = true))
        assertTrue(EinkRefresh.flashesOnSwipe(einkActive = true))
        assertFalse(EinkRefresh.flashesOnSwipe(einkActive = false))
    }

    @Test
    fun `the hold is clamped to 50 to 1000 and the defaults keep 80 and 60`() {
        assertEquals(50, EinkRefresh.clampHoldMillis(1))
        assertEquals(1000, EinkRefresh.clampHoldMillis(5000))
        assertEquals(80, EinkRefresh.DEFAULT_HOLD_MILLIS)
        assertEquals(60, EinkRefresh.FADE_MILLIS)
        assertEquals(0xFFFFFFFF.toInt(), FlashColor.White.argb)
    }

    @Test
    fun `the first position is always written and an unmoved one is not`() {
        assertTrue(ProgressCadence.shouldWrite(null, 0.0, "c1", 0.0))
        assertFalse(ProgressCadence.shouldWrite("c1", 0.30, "c1", 0.302))
    }

    @Test
    fun `a real move is written forward or back and another chapter at the same fraction`() {
        assertTrue(ProgressCadence.shouldWrite("c1", 0.30, "c1", 0.31))
        assertTrue(ProgressCadence.shouldWrite("c1", 0.30, "c1", 0.29))
        assertTrue(ProgressCadence.shouldWrite("c1", 0.30, "c2", 0.30))
    }

    @Test
    fun `an unlanded resume holds its seed but a real position does not`() {
        assertTrue(ProgressCadence.holdsUnlandedSeed(0.6, 0.0))
        assertFalse(ProgressCadence.holdsUnlandedSeed(0.6, 0.4))
        assertFalse(ProgressCadence.holdsUnlandedSeed(null, 0.0))
    }

    @Test
    fun `a push is much rarer than a local write`() {
        assertTrue(ProgressCadence.PUSH_INTERVAL_MILLIS > ProgressCadence.WRITE_INTERVAL_MILLIS * 10)
        assertNull(HideSensitivity.Lowest.delayMillis)
        assertEquals(30_000L, HideSensitivity.Low.delayMillis)
    }
}
