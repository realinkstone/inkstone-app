package moe.boundless.feature.reader.comic.input

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The decision of a paged step and the pan of a tall page (`_pagedStep` and `_panTallPage` of the Flutter reader). */
class PagedStepTest {
    @Test
    fun `forward turns until the last cell and then changes chapter`() {
        assertEquals(PagedMove.Turn, PagedStep.decide(forward = true, cell = 0, cellCount = 3))
        assertEquals(PagedMove.Turn, PagedStep.decide(forward = true, cell = 1, cellCount = 3))
        assertEquals(PagedMove.Chapter, PagedStep.decide(forward = true, cell = 2, cellCount = 3))
    }

    @Test
    fun `back turns until the first cell and then changes chapter`() {
        assertEquals(PagedMove.Turn, PagedStep.decide(forward = false, cell = 2, cellCount = 3))
        assertEquals(PagedMove.Turn, PagedStep.decide(forward = false, cell = 1, cellCount = 3))
        assertEquals(PagedMove.Chapter, PagedStep.decide(forward = false, cell = 0, cellCount = 3))
    }

    @Test
    fun `a chapter of one cell or none changes chapter either way`() {
        assertEquals(PagedMove.Chapter, PagedStep.decide(forward = true, cell = 0, cellCount = 1))
        assertEquals(PagedMove.Chapter, PagedStep.decide(forward = false, cell = 0, cellCount = 1))
        assertEquals(PagedMove.Chapter, PagedStep.decide(forward = true, cell = 0, cellCount = 0))
        assertEquals(PagedMove.Chapter, PagedStep.decide(forward = false, cell = 0, cellCount = 0))
    }

    @Test
    fun `a pan goes in even steps of at most eighty percent of the viewport`() {
        // 1000 over a 500 viewport needs three steps of a third, none above 400.
        val first = assertNotNull(PagedPan.nextOffset(overflow = 1000.0, offset = 0.0, viewportHeight = 500.0, forward = true))
        val second = assertNotNull(PagedPan.nextOffset(1000.0, first, 500.0, forward = true))
        val third = assertNotNull(PagedPan.nextOffset(1000.0, second, 500.0, forward = true))

        assertEquals(1000.0 / 3, first, 1e-9)
        assertEquals(2000.0 / 3, second, 1e-9)
        assertEquals(1000.0, third, 1e-9)
        assertTrue(first <= 400.0)
        assertNull(PagedPan.nextOffset(1000.0, third, 500.0, forward = true))
    }

    @Test
    fun `a pan never leaves a sliver for the last step`() {
        // 410 over a 500 viewport: one step of 400 would leave 10, so it is two of 205.
        val first = assertNotNull(PagedPan.nextOffset(410.0, 0.0, 500.0, forward = true))

        assertEquals(205.0, first, 1e-9)
    }

    @Test
    fun `a pan back retraces the steps and stops at the top`() {
        val back = assertNotNull(PagedPan.nextOffset(1000.0, 1000.0, 500.0, forward = false))

        assertEquals(2000.0 / 3, back, 1e-9)
        assertNull(PagedPan.nextOffset(1000.0, 0.0, 500.0, forward = false))
    }

    @Test
    fun `a page that overflows by less than a point or a step shorter than one is not panned`() {
        assertNull(PagedPan.nextOffset(overflow = 0.5, offset = 0.0, viewportHeight = 500.0, forward = true))
        assertNull(PagedPan.nextOffset(overflow = 1000.0, offset = 999.5, viewportHeight = 500.0, forward = true))
        assertNull(PagedPan.nextOffset(overflow = 1000.0, offset = 0.0, viewportHeight = 0.0, forward = true))
    }
}
