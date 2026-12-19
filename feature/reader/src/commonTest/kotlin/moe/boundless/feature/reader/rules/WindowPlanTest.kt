package moe.boundless.feature.reader.rules

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.core.model.reader.RotationLock
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.platform.ReaderDevice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the window is asked for, for every combination the settings and the device can make. */
class WindowPlanTest {
    private class Device(
        override val rotationLockIgnored: Boolean = false,
    ) : ReaderDevice {
        override val tier: PerformanceTier = PerformanceTier.Standard
        override val isLargeWindow: Boolean = false
        override val supportsEink: Boolean = false
    }

    private fun comic(
        comic: ComicReaderSettings = ComicReaderSettings(),
        session: RotationLock? = null,
        device: ReaderDevice = Device(),
        auto: Boolean = false,
    ) = WindowPlan.of(ReaderKind.Comic, comic, NovelReaderSettings(), session, device, auto)

    private fun novel(
        novel: NovelReaderSettings = NovelReaderSettings(),
        session: RotationLock? = null,
        device: ReaderDevice = Device(),
    ) = WindowPlan.of(ReaderKind.Novel, ComicReaderSettings(), novel, session, device, autoScrolling = false)

    @Test
    fun `the defaults hide the bars and fill the cutout and leave the screen and the orientation alone`() {
        val plan = comic()

        assertTrue(plan.immersive)
        assertTrue(plan.contentInCutout)
        assertFalse(plan.keepAwake)
        assertEquals(RotationLock.Automatic, plan.orientation)
    }

    @Test
    fun `full screen off shows the bars and takes the cutout setting with it`() {
        val plan = comic(ComicReaderSettings(fullScreen = false, showContentInCutout = true))

        assertFalse(plan.immersive)
        assertFalse(plan.contentInCutout)
    }

    @Test
    fun `a comic draws into the cutout only when asked and only in full screen`() {
        assertTrue(comic(ComicReaderSettings(showContentInCutout = true)).contentInCutout)
        assertFalse(comic(ComicReaderSettings(showContentInCutout = false)).contentInCutout)
    }

    @Test
    fun `a novel never draws into the cutout`() {
        assertFalse(novel().contentInCutout)
    }

    @Test
    fun `keep screen on follows the setting of the open reader`() {
        assertTrue(comic(ComicReaderSettings(keepScreenOn = true)).keepAwake)
        assertTrue(novel(NovelReaderSettings(keepScreenOn = true)).keepAwake)
        assertFalse(novel(NovelReaderSettings(keepScreenOn = false)).keepAwake)
        assertFalse(comic(ComicReaderSettings(keepScreenOn = false), auto = false).keepAwake)
    }

    @Test
    fun `a running auto scroll keeps the screen awake without the setting`() {
        assertTrue(comic(auto = true).keepAwake)
    }

    @Test
    fun `each rotation lock is asked for as it is`() {
        for (lock in RotationLock.entries) {
            assertEquals(lock, comic(ComicReaderSettings(rotationLock = lock)).orientation)
            assertEquals(lock, novel(NovelReaderSettings(rotationLock = lock)).orientation)
        }
    }

    @Test
    fun `the rotation held by the rotate button wins over the setting`() {
        val plan = comic(ComicReaderSettings(rotationLock = RotationLock.Portrait), session = RotationLock.Landscape)

        assertEquals(RotationLock.Landscape, plan.orientation)
    }

    @Test
    fun `the rotate button freeing the screen wins over a lock too`() {
        val plan = comic(ComicReaderSettings(rotationLock = RotationLock.Landscape), session = RotationLock.Automatic)

        assertEquals(RotationLock.Automatic, plan.orientation)
    }

    @Test
    fun `a device that ignores the lock stays automatic whatever is asked`() {
        val device = Device(rotationLockIgnored = true)

        assertEquals(RotationLock.Automatic, comic(ComicReaderSettings(rotationLock = RotationLock.Portrait), device = device).orientation)
        assertEquals(RotationLock.Automatic, comic(session = RotationLock.Landscape, device = device).orientation)
        assertEquals(RotationLock.Automatic, novel(NovelReaderSettings(rotationLock = RotationLock.Landscape), device = device).orientation)
    }

    @Test
    fun `the plan of the state reads the open reader and waits for a kind`() {
        assertNull(WindowPlan.of(ReaderUiState(), Device()))

        val state =
            ReaderUiState(
                kind = ReaderKind.Comic,
                comicSettings = ComicReaderSettings(fullScreen = false),
                sessionRotation = RotationLock.Portrait,
                autoScroll = ReaderAutoScroll(playing = true),
            )
        val plan = WindowPlan.of(state, Device())

        assertEquals(WindowPlan(immersive = false, contentInCutout = false, keepAwake = true, orientation = RotationLock.Portrait), plan)
    }
}
