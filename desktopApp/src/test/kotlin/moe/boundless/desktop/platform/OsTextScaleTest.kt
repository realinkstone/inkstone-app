package moe.boundless.desktop.platform

import kotlin.test.Test
import kotlin.test.assertEquals

class OsTextScaleTest {
    @Test
    fun `no value means no scaling`() = assertEquals(1f, osTextScaleOf(null))

    @Test
    fun `a percent is a multiplier`() {
        assertEquals(1f, osTextScaleOf(100))
        assertEquals(1.5f, osTextScaleOf(150))
        assertEquals(2.25f, osTextScaleOf(225))
    }

    @Test
    fun `out of range values are clamped`() {
        assertEquals(1f, osTextScaleOf(0))
        assertEquals(1f, osTextScaleOf(-40))
        assertEquals(2.25f, osTextScaleOf(900))
    }
}
