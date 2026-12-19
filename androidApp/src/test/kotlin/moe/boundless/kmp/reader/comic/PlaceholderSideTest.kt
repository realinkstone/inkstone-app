package moe.boundless.kmp.reader.comic

import moe.boundless.core.model.reader.PageDecoding
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaceholderSideTest {
    @Test
    fun `a tall webtoon slice gets a small copy wide enough to read`() {
        val side = PageDecoding.placeholderLongestSide(690, 15000)
        assertEquals(PageDecoding.PLACEHOLDER_MAX_SIDE, side)
        assertTrue(690 * side / 15000 > 250, "the copy is ${690 * side / 15000} wide")
    }

    @Test
    fun `an ordinary page keeps the old side and a small one its own`() {
        assertEquals(PageDecoding.PLACEHOLDER_SIDE, PageDecoding.placeholderLongestSide(690, 3000))
        assertEquals(800, PageDecoding.placeholderLongestSide(800, 600))
    }
}
