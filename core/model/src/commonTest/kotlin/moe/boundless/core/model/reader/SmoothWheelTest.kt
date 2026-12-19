package moe.boundless.core.model.reader

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SmoothWheelTest {
    @Test
    fun `rolling the wheel away from the reader queues a scroll up and toward the reader a scroll down`() {
        assertEquals(-96.0, SmoothWheel.queue(0.0, 1.0, 96.0, 3000.0))
        assertEquals(96.0, SmoothWheel.queue(0.0, -1.0, 96.0, 3000.0))
        assertEquals(-192.0, SmoothWheel.queue(-96.0, 1.0, 96.0, 3000.0))
    }

    @Test
    fun `the queue never holds more than the limit`() {
        assertEquals(-3000.0, SmoothWheel.queue(-2990.0, 5.0, 96.0, 3000.0))
        assertEquals(3000.0, SmoothWheel.queue(2990.0, -5.0, 96.0, 3000.0))
    }

    @Test
    fun `a step moves a share of what remains in the direction it remains`() {
        val down = SmoothWheel.step(200.0, 16.0)
        assertTrue(down in 1.0..200.0)
        val up = SmoothWheel.step(-200.0, 16.0)
        assertEquals(-down, up)
    }

    @Test
    fun `a longer frame moves more and a frame of nothing still ends the tail`() {
        assertTrue(SmoothWheel.step(500.0, 32.0) > SmoothWheel.step(500.0, 8.0))
        assertEquals(1.0, SmoothWheel.step(500.0, 0.0))
    }

    @Test
    fun `a glide always arrives and never overshoots`() {
        var remaining = 960.0
        var travelled = 0.0
        var frames = 0
        while (!SmoothWheel.finished(remaining) && frames < 10_000) {
            val move = SmoothWheel.step(remaining, 16.0)
            assertTrue(abs(move) <= abs(remaining))
            remaining -= move
            travelled += move
            frames += 1
        }
        assertTrue(SmoothWheel.finished(remaining))
        assertTrue(abs(travelled - 960.0) < 1.0)
        // About two thirds of a second at 60 frames, not an instant jump and not a crawl.
        assertTrue(frames in 20..200, "frames=$frames")
    }

    @Test
    fun `a pixel or less is finished`() {
        assertTrue(SmoothWheel.finished(0.4))
        assertTrue(SmoothWheel.finished(-0.4))
        assertEquals(0.3, SmoothWheel.step(0.3, 16.0))
    }
}
