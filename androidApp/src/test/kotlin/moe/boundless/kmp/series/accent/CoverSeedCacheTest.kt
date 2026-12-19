package moe.boundless.kmp.series.accent

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The small memory of cover seeds: 60 covers, least recently used out first. */
class CoverSeedCacheTest {
    @Test
    fun `it keeps 60 covers`() {
        assertEquals(60, CoverSeedCache.MAX_ENTRIES)
        val cache = CoverSeedCache()
        repeat(80) { cache.put("cover$it", it) }
        assertEquals(60, cache.size())
    }

    @Test
    fun `the oldest cover goes first`() {
        val cache = CoverSeedCache(capacity = 3)
        cache.put("a", 1)
        cache.put("b", 2)
        cache.put("c", 3)
        cache.put("d", 4)
        assertNull(cache.get("a"))
        assertEquals(2, cache.get("b"))
        assertEquals(4, cache.get("d"))
    }

    @Test
    fun `a read counts as a use`() {
        val cache = CoverSeedCache(capacity = 3)
        cache.put("a", 1)
        cache.put("b", 2)
        cache.put("c", 3)
        cache.get("a")
        cache.put("d", 4)
        assertEquals(1, cache.get("a"))
        assertNull(cache.get("b"))
    }

    @Test
    fun `an unknown cover has no seed`() {
        assertNull(CoverSeedCache().get("nothing"))
    }

    @Test
    fun `putting a cover again replaces its seed and keeps one entry`() {
        val cache = CoverSeedCache()
        cache.put("a", 1)
        cache.put("a", 9)
        assertEquals(9, cache.get("a"))
        assertEquals(1, cache.size())
    }
}
