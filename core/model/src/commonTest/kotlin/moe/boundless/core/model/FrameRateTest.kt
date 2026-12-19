package moe.boundless.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FrameRateTest {
    @Test
    fun `a fresh install is unlocked everywhere`() {
        val settings = FrameRateSettings.decode(null)

        assertEquals(FrameRateChoice.Maximum, settings.base)
        for (area in FrameRateArea.entries) assertEquals(FrameRateChoice.Maximum, settings.choiceFor(area))
    }

    @Test
    fun `an area follows the app until it is given its own and follows it again when cleared`() {
        val locked = FrameRateSettings(base = FrameRateChoice.Fps60).with(FrameRateArea.Reader, FrameRateChoice.Fps30)

        assertEquals(FrameRateChoice.Fps60, locked.choiceFor(FrameRateArea.Library))
        assertEquals(FrameRateChoice.Fps30, locked.choiceFor(FrameRateArea.Reader))
        assertEquals(FrameRateChoice.Fps60, locked.with(FrameRateArea.Reader, null).choiceFor(FrameRateArea.Reader))
    }

    @Test
    fun `the settings round trip through their stored text`() {
        val settings =
            FrameRateSettings(
                FrameRateChoice.Fps90,
            ).with(FrameRateArea.Library, FrameRateChoice.Maximum).with(FrameRateArea.Series, FrameRateChoice.Fps30)

        assertEquals("90;library=max;series=30", settings.encode())
        assertEquals(settings, FrameRateSettings.decode(settings.encode()))
    }

    @Test
    fun `a name this build does not know is left out and damage reads as the defaults`() {
        assertEquals(FrameRateSettings(FrameRateChoice.Fps60), FrameRateSettings.decode("60;mars=30;library=999;=;reader"))
        assertEquals(FrameRateSettings(), FrameRateSettings.decode("nonsense"))
        assertEquals(FrameRateSettings(), FrameRateSettings.decode(""))
    }

    @Test
    fun `a display offers Maximum and the locks it can reach`() {
        assertEquals(
            listOf(FrameRateChoice.Maximum, FrameRateChoice.Fps90, FrameRateChoice.Fps60, FrameRateChoice.Fps30),
            FrameRateChoice.offeredFor(90),
        )
        assertEquals(listOf(FrameRateChoice.Maximum, FrameRateChoice.Fps60, FrameRateChoice.Fps30), FrameRateChoice.offeredFor(60))
    }

    @Test
    fun `the target is the top rate when unlocked the closest at or below a lock and the lowest when the lock is lower than all`() {
        val rates = listOf(60f, 90f, 120f)

        assertEquals(120f, FrameRateSettings.targetFor(FrameRateChoice.Maximum, rates))
        assertEquals(90f, FrameRateSettings.targetFor(FrameRateChoice.Fps90, rates))
        assertEquals(60f, FrameRateSettings.targetFor(FrameRateChoice.Fps60, rates))
        assertEquals(60f, FrameRateSettings.targetFor(FrameRateChoice.Fps30, rates), "the display has nothing lower")
        assertEquals(90f, FrameRateSettings.targetFor(FrameRateChoice.Fps120, listOf(60f, 90f)))
        assertNull(FrameRateSettings.targetFor(FrameRateChoice.Maximum, emptyList()))
    }
}
