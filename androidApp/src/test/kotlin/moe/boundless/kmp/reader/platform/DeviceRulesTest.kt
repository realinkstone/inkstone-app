package moe.boundless.kmp.reader.platform

import moe.boundless.core.model.reader.PerformanceTier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DeviceRulesTest {
    private val gb = 1024L * 1024 * 1024

    private fun facts(
        memory: Long? = 6 * gb,
        lowRam: Boolean = false,
        saver: Boolean = false,
        width: Int = 411,
        height: Int = 891,
    ) = DeviceFacts(memory, lowRam, saver, width, height)

    @Test
    fun `a phone with plenty of memory is standard`() {
        assertEquals(PerformanceTier.Standard, DeviceRules.tier(facts()))
    }

    @Test
    fun `a 3 GB phone is light and a 4 GB phone is not`() {
        assertEquals(PerformanceTier.Light, DeviceRules.tier(facts(memory = 2_800L * 1024 * 1024)))
        assertEquals(PerformanceTier.Standard, DeviceRules.tier(facts(memory = 3_700L * 1024 * 1024)))
    }

    @Test
    fun `the boundary is 3200 megabytes`() {
        val limit = 3200L * 1024 * 1024
        assertEquals(PerformanceTier.Light, DeviceRules.tier(facts(memory = limit - 1)))
        assertEquals(PerformanceTier.Standard, DeviceRules.tier(facts(memory = limit)))
    }

    @Test
    fun `a low RAM device is light whatever it reports`() {
        assertEquals(PerformanceTier.Light, DeviceRules.tier(facts(lowRam = true)))
    }

    @Test
    fun `battery saver makes any phone light`() {
        assertEquals(PerformanceTier.Light, DeviceRules.tier(facts(saver = true)))
    }

    @Test
    fun `memory that is not reported is standard`() {
        assertEquals(PerformanceTier.Standard, DeviceRules.tier(facts(memory = null)))
    }

    @Test
    fun `a phone is not a large window in either turn`() {
        assertFalse(DeviceRules.isLargeWindow(facts(width = 411, height = 891)))
        assertFalse(DeviceRules.isLargeWindow(facts(width = 891, height = 411)))
    }

    @Test
    fun `a tablet and an unfolded foldable are large`() {
        assertTrue(DeviceRules.isLargeWindow(facts(width = 1280, height = 800)))
        assertTrue(DeviceRules.isLargeWindow(facts(width = 600, height = 960)))
        assertTrue(DeviceRules.isLargeWindow(facts(width = 800, height = 480)))
    }

    @Test
    fun `a split screen window narrower than 600 dp is not large`() {
        assertFalse(DeviceRules.isLargeWindow(facts(width = 599, height = 1000)))
    }
}
