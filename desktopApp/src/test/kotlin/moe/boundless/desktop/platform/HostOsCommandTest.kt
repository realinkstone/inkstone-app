package moe.boundless.desktop.platform

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HostOsCommandTest {
    @Test
    fun `Command is the command key on a Mac`() {
        assertTrue(HostOs.command(ctrl = false, meta = true, os = HostOs.MacOs))
        assertTrue(HostOs.command(ctrl = true, meta = false, os = HostOs.MacOs))
    }

    @Test
    fun `only Control is the command key on Windows`() {
        assertTrue(HostOs.command(ctrl = true, meta = false, os = HostOs.Windows))
        assertFalse(HostOs.command(ctrl = false, meta = true, os = HostOs.Windows))
    }
}
