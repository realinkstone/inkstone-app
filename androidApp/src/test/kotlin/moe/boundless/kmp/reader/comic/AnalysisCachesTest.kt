package moe.boundless.kmp.reader.comic

import moe.boundless.core.model.reader.CropInsets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnalysisCachesTest {
    private val insets = CropInsets(0.1, 0.0, 0.1, 0.0)

    @Test
    fun `a scan is kept for its page`() {
        val cache = CropCache()
        cache.touch("a")
        cache.put("a", 3, insets)
        assertTrue(cache.has("a", 3))
        assertEquals(insets, cache.get("a", 3))
        assertFalse(cache.has("a", 4))
    }

    @Test
    fun `a scan that found nothing is still an answer`() {
        val cache = CropCache()
        cache.touch("a")
        cache.put("a", 1, null)
        assertTrue(cache.has("a", 1))
        assertNull(cache.get("a", 1))
    }

    @Test
    fun `only the last three chapters are kept`() {
        val cache = CropCache()
        for (id in listOf("a", "b", "c", "d")) {
            cache.touch(id)
            cache.put(id, 0, insets)
        }
        assertFalse(cache.has("a", 0))
        assertTrue(cache.has("b", 0))
        assertTrue(cache.has("d", 0))
    }

    @Test
    fun `reading a chapter again keeps it from being the oldest`() {
        val cache = CropCache()
        for (id in listOf("a", "b", "c")) {
            cache.touch(id)
            cache.put(id, 0, insets)
        }
        cache.touch("a")
        cache.touch("d")
        cache.put("d", 0, insets)
        assertTrue(cache.has("a", 0))
        assertFalse(cache.has("b", 0))
    }

    @Test
    fun `a scan that lands after its chapter aged out is dropped`() {
        val cache = CropCache()
        for (id in listOf("a", "b", "c", "d")) cache.touch(id)
        cache.put("a", 0, insets)
        assertFalse(cache.has("a", 0))
    }

    @Test
    fun `colours are kept and the oldest goes past the limit`() {
        val cache = SampleCache(max = 2)
        cache.put("p1", 0xFF000000.toInt())
        cache.put("p2", 0xFFFFFFFF.toInt())
        assertEquals(0xFF000000.toInt(), cache.get("p1"))
        cache.put("p3", 0xFF336699.toInt())
        assertFalse(cache.has("p2"))
        assertTrue(cache.has("p1"))
        assertTrue(cache.has("p3"))
    }

    @Test
    fun `a page with no colour is still sampled once`() {
        val cache = SampleCache()
        cache.put("p1", null)
        assertTrue(cache.has("p1"))
        assertNull(cache.get("p1"))
    }
}
