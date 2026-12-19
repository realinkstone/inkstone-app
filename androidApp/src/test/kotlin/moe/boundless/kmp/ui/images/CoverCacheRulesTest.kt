package moe.boundless.kmp.ui.images

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoverCacheRulesTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L

    @Test
    fun `a stored answer is used as it is for thirty days whatever its headers said`() {
        assertEquals(30 * day, CoverCacheRules.KEPT_MILLIS)
        assertTrue(CoverCacheRules.keeps(code = 200, answeredAtMillis = now, nowMillis = now))
        assertTrue(CoverCacheRules.keeps(code = 200, answeredAtMillis = now - 29 * day, nowMillis = now))
        assertTrue(CoverCacheRules.keeps(code = 200, answeredAtMillis = now - 30 * day, nowMillis = now))
    }

    @Test
    fun `an older answer is left to the default strategy`() {
        assertFalse(CoverCacheRules.keeps(code = 200, answeredAtMillis = now - 30 * day - 1, nowMillis = now))
    }

    @Test
    fun `an answer from the future is not trusted`() {
        assertFalse(CoverCacheRules.keeps(code = 200, answeredAtMillis = now + 1, nowMillis = now))
    }

    @Test
    fun `only a 2xx is kept or stored`() {
        for (code in listOf(200, 201, 204, 299)) {
            assertTrue(CoverCacheRules.stores(code), "$code")
            assertTrue(CoverCacheRules.keeps(code, now, now), "$code")
        }
        for (code in listOf(100, 199, 300, 304, 404, 500)) {
            assertFalse(CoverCacheRules.stores(code), "$code")
            assertFalse(CoverCacheRules.keeps(code, now, now), "$code")
        }
    }
}
