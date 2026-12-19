package moe.boundless.desktop.ui.shell

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WheelUnitsTest {
    @Test
    fun `a Mac keeps its own momentum and adds none`() {
        val mac = WindowScrollConfig(animated = true, mac = true) { 3 }
        assertFalse(mac.smooth())
        assertTrue(mac.precise(null))
        assertTrue(WindowScrollConfig(animated = true, mac = false) { 3 }.smooth())
    }
}
