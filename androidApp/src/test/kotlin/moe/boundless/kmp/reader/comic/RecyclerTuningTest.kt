package moe.boundless.kmp.reader.comic

import moe.boundless.core.model.reader.PerformanceTier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecyclerTuningTest {
    @Test
    fun `a strip keeps more views than a pager`() {
        assertTrue(
            RecyclerTuning.viewCacheSize(PerformanceTier.Standard, strip = true) >
                RecyclerTuning.viewCacheSize(PerformanceTier.Standard, strip = false),
        )
    }

    @Test
    fun `a light device keeps fewer views`() {
        for (strip in listOf(true, false)) {
            assertTrue(
                RecyclerTuning.viewCacheSize(PerformanceTier.Light, strip) < RecyclerTuning.viewCacheSize(PerformanceTier.Standard, strip),
            )
        }
    }

    @Test
    fun `the sizes are the ones the design names`() {
        assertEquals(6, RecyclerTuning.viewCacheSize(PerformanceTier.Standard, strip = true))
        assertEquals(2, RecyclerTuning.viewCacheSize(PerformanceTier.Light, strip = true))
        assertEquals(1600, RecyclerTuning.STRIP_LOOKAHEAD_DP)
    }
}
