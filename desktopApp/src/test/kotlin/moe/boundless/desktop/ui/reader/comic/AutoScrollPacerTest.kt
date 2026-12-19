package moe.boundless.desktop.ui.reader.comic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AutoScrollPacerTest {
    private val frame60 = 16_666_667L
    private val frame120 = 8_333_333L

    @Test
    fun `a second of frames moves the strip by its speed`() {
        val pacer = AutoScrollPacer()
        var total = 0
        repeat(60) { total += pacer.step(frame60, pointsPerSecond = 60.0, density = 3f) }
        assertNear(180, total, 3)
    }

    @Test
    fun `a fast display keeps the same speed because the remainder is carried`() {
        val pacer = AutoScrollPacer()
        var total = 0
        repeat(120) { total += pacer.step(frame120, pointsPerSecond = 60.0, density = 1f) }
        assertNear(60, total, 1)
    }

    @Test
    fun `a frame that took too long counts as 100 ms`() {
        val pacer = AutoScrollPacer()
        assertEquals(100, pacer.step(5_000_000_000L, pointsPerSecond = 1000.0, density = 1f))
    }

    @Test
    fun `a reset forgets the remainder`() {
        val pacer = AutoScrollPacer()
        pacer.step(frame120, 60.0, 1f)
        pacer.reset()
        assertEquals(0, pacer.step(0L, 60.0, 1f))
    }

    @Test
    fun `it runs only while playing with no finger down`() {
        assertTrue(AutoScrollPacer.runs(playing = true, touching = false, chromeVisible = true, pauseWithChrome = false))
        assertFalse(AutoScrollPacer.runs(playing = false, touching = false, chromeVisible = false, pauseWithChrome = false))
        assertFalse(AutoScrollPacer.runs(playing = true, touching = true, chromeVisible = false, pauseWithChrome = false))
    }

    @Test
    fun `it waits for the controls to hide when the setting asks`() {
        assertFalse(AutoScrollPacer.runs(playing = true, touching = false, chromeVisible = true, pauseWithChrome = true))
        assertTrue(AutoScrollPacer.runs(playing = true, touching = false, chromeVisible = false, pauseWithChrome = true))
    }

    private fun assertNear(
        expected: Int,
        actual: Int,
        tolerance: Int,
    ) = assertTrue(kotlin.math.abs(expected - actual) <= tolerance, "expected $expected within $tolerance but was $actual")
}
