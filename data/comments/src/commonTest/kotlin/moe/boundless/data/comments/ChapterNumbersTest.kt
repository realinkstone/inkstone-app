package moe.boundless.data.comments

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChapterNumbersTest {
    @Test
    fun `a number is kept at two decimals and an unusable one is null`() {
        assertEquals(12.35, ChapterNumbers.normalize(12.349))
        assertEquals(0.0, ChapterNumbers.normalize(0.0))
        assertNull(ChapterNumbers.normalize(-1.0))
        assertNull(ChapterNumbers.normalize(100000.0))
        assertNull(ChapterNumbers.normalize(Double.NaN))
        assertNull(ChapterNumbers.normalize(Double.POSITIVE_INFINITY))
        assertNull(ChapterNumbers.normalize(null))
    }

    @Test
    fun `a label gives its first marked number and a bare one`() {
        assertEquals(12.0, ChapterNumbers.parse("Chapter 12"))
        assertEquals(12.5, ChapterNumbers.parse("ch. 12.5"))
        assertEquals(7.0, ChapterNumbers.parse("Episode #7"))
        assertEquals(30.0, ChapterNumbers.parse("30"))
        assertEquals(30.0, ChapterNumbers.parse("#30"))
        assertNull(ChapterNumbers.parse("Vol. 3"))
        assertNull(ChapterNumbers.parse("Prologue"))
        assertNull(ChapterNumbers.parse("  "))
        assertNull(ChapterNumbers.parse(null))
    }

    @Test
    fun `a number never matches inside a word`() {
        assertNull(ChapterNumbers.parse("Search 12"))
    }

    @Test
    fun `a chapter reads as it does in Ch dot`() {
        assertEquals("12", ChapterNumbers.format(12.0))
        assertEquals("12.5", ChapterNumbers.format(12.5))
        assertEquals("12.25", ChapterNumbers.format(12.25))
        assertEquals("Ch. 12.5", ChapterNumbers.labelOf(12.5))
    }

    @Test
    fun `chapters compare at the two decimals the server keeps`() {
        assertTrue(ChapterNumbers.same(1.001, 1.0))
        assertFalse(ChapterNumbers.same(1.01, 1.0))
        assertTrue(ChapterNumbers.after(2.0, 1.99))
        assertFalse(ChapterNumbers.after(1.004, 1.0))
    }
}
