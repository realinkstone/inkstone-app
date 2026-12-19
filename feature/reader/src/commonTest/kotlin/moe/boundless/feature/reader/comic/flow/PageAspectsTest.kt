package moe.boundless.feature.reader.comic.flow

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The aspects the renderers report and the wide page rule over them (`_isWidePage` and `_learnPageAspect` of the Flutter screen). */
class PageAspectsTest {
    @Test
    fun `a page above one point one five is wide and one at the limit is not`() {
        val aspects = PageAspects()
        aspects.record("c1", 3, 1.16)
        aspects.record("c1", 4, 1.15)
        aspects.record("c1", 5, 0.7)

        assertTrue(aspects.isWide("c1", 3))
        assertFalse(aspects.isWide("c1", 4))
        assertFalse(aspects.isWide("c1", 5))
    }

    @Test
    fun `the first page is never wide however wide it is`() {
        val aspects = PageAspects()
        aspects.record("c1", 0, 2.0)

        assertFalse(aspects.isWide("c1", 0))
        assertEquals(2.0, aspects.aspectOf("c1", 0))
    }

    @Test
    fun `a page that has not decoded is not wide and has no aspect`() {
        val aspects = PageAspects()

        assertFalse(aspects.isWide("c1", 2))
        assertNull(aspects.aspectOf("c1", 2))
    }

    @Test
    fun `a size that is not a positive number says nothing`() {
        val aspects = PageAspects()
        aspects.record("c1", 1, 0.0)
        aspects.record("c1", 2, -1.0)
        aspects.record("c1", 3, Double.NaN)
        aspects.record("c1", 4, Double.POSITIVE_INFINITY)

        for (page in 1..4) assertNull(aspects.aspectOf("c1", page))
    }

    @Test
    fun `the same page of two chapters keeps two aspects and a later report replaces the earlier`() {
        val aspects = PageAspects()
        aspects.record("c1", 1, 0.5)
        aspects.record("c2", 1, 1.4)
        aspects.record("c1", 1, 1.3)

        assertEquals(1.3, aspects.aspectOf("c1", 1))
        assertEquals(1.4, aspects.aspectOf("c2", 1))
        assertTrue(aspects.isWide("c1", 1))
    }

    @Test
    fun `clearing forgets everything`() {
        val aspects = PageAspects()
        aspects.record("c1", 1, 1.4)
        aspects.clear()

        assertNull(aspects.aspectOf("c1", 1))
        assertFalse(aspects.isWide("c1", 1))
    }
}
