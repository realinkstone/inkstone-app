package moe.boundless.ui.app.downloads

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DownloadsRulesTest {
    private val keys = listOf("a", "b", "c")

    @Test
    fun `moving a row down swaps it with the next`() = assertEquals(listOf("b", "a", "c"), DownloadsRules.movedBy(keys, "a", 1))

    @Test
    fun `moving the first row up is nothing`() = assertNull(DownloadsRules.movedBy(keys, "a", -1))

    @Test
    fun `moving the last row down is nothing`() = assertNull(DownloadsRules.movedBy(keys, "c", 1))

    @Test
    fun `an unknown row does not move`() = assertNull(DownloadsRules.movedBy(keys, "z", 1))

    @Test
    fun `a slider snaps to its step and stays in range`() {
        assertEquals(10, DownloadsRules.snapped(raw = 9.2, min = 0, max = 20, step = 5))
        assertEquals(20, DownloadsRules.snapped(raw = 99.0, min = 0, max = 20, step = 5))
        assertEquals(0, DownloadsRules.snapped(raw = -4.0, min = 0, max = 20, step = 5))
    }
}
