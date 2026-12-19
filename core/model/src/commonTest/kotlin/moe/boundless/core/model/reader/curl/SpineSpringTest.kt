package moe.boundless.core.model.reader.curl

import kotlin.test.Test
import kotlin.test.assertTrue

class SpineSpringTest {
    @Test
    fun `a leaf settles slower than a sheet`() {
        assertTrue(SpineSpring.duration(0.5, 1.0, 0.0) > CurlSpring.duration(0.5, 1.0, 0.0) * 1.3)
    }

    @Test
    fun `a leaf lands in about three quarters of a second from half way`() {
        val seconds = SpineSpring.duration(0.5, 1.0, 0.0)
        assertTrue(seconds in 0.45..1.1, "took $seconds")
    }

    @Test
    fun `a leaf never overshoots the page it lands on`() {
        var last = 0.3
        for (step in 0..200) {
            val position = SpineSpring.at(0.3, 1.0, 1.2, step * 0.01).position
            assertTrue(position <= 1.0 + 1e-9, "overshot at $step: $position")
            assertTrue(position >= last - 1e-9, "went back at $step")
            last = position
        }
    }

    @Test
    fun `a harder flick lands sooner`() {
        assertTrue(SpineSpring.duration(0.4, 1.0, 3.0) < SpineSpring.duration(0.4, 1.0, 0.0))
    }

    @Test
    fun `a timed turn of a spread is longer than a timed turn of a sheet`() {
        assertTrue(CurlGesture.AUTO_SPINE_MILLIS > CurlGesture.AUTO_SHEET_MILLIS)
    }
}
