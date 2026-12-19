package moe.boundless.desktop.ui.reader

import kotlin.test.Test
import kotlin.test.assertEquals

class WheelPagerTest {
    @Test
    fun `a swipe with its momentum turns one page`() {
        val pager = WheelPager(1f)
        val turns = (0 until 90).sumOf { pager.feed(3f, precise = true, now = it * 16L) }
        assertEquals(1, turns)
    }

    @Test
    fun `the next swipe turns again after a quiet moment`() {
        val pager = WheelPager(1f)
        assertEquals(1, pager.feed(3f, precise = true, now = 1_000L))
        assertEquals(-1, pager.feed(-3f, precise = true, now = 1_500L))
    }

    @Test
    fun `a swipe that panned does not also turn`() {
        val pager = WheelPager(1f)
        pager.spend(1_000L)
        assertEquals(0, pager.feed(5f, precise = true, now = 1_016L))
    }

    @Test
    fun `each notch of a wheel turns a page`() {
        val pager = WheelPager()
        assertEquals(1, pager.feed(1f, precise = false, now = 1_000L))
        assertEquals(1, pager.feed(1f, precise = false, now = 1_300L))
    }

    @Test
    fun `small amounts add up to a turn`() {
        val pager = WheelPager()
        assertEquals(0, pager.feed(1.5f, precise = true, now = 1_000L))
        assertEquals(1, pager.feed(1.5f, precise = true, now = 1_016L))
    }
}
