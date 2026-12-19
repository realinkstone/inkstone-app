package moe.boundless.feature.reader.novel.viewport

import kotlin.test.Test
import kotlin.test.assertEquals

/** The decision of one step through a novel, as pure arithmetic. */
class NovelPageStepTest {
    @Test
    fun `a paged step turns while a page lies that way and changes chapter off the ends`() {
        assertEquals(NovelMove.Turn, NovelPageStep.paged(forward = true, page = 3, pageCount = 10, hasPrevious = true))
        assertEquals(NovelMove.Chapter, NovelPageStep.paged(forward = true, page = 9, pageCount = 10, hasPrevious = true))
        assertEquals(NovelMove.Turn, NovelPageStep.paged(forward = false, page = 1, pageCount = 10, hasPrevious = false))
        assertEquals(NovelMove.Chapter, NovelPageStep.paged(forward = false, page = 0, pageCount = 10, hasPrevious = true))
    }

    @Test
    fun `a paged step back off the first page of the first chapter goes nowhere`() {
        assertEquals(NovelMove.Nothing, NovelPageStep.paged(forward = false, page = 0, pageCount = 10, hasPrevious = false))
    }

    @Test
    fun `a one page chapter steps on to the next chapter and back to the one before`() {
        assertEquals(NovelMove.Chapter, NovelPageStep.paged(forward = true, page = 0, pageCount = 1, hasPrevious = true))
        assertEquals(NovelMove.Chapter, NovelPageStep.paged(forward = false, page = 0, pageCount = 1, hasPrevious = true))
    }

    @Test
    fun `a scrolling step moves until the end and then changes chapter`() {
        assertEquals(NovelMove.Scroll, NovelPageStep.scrolled(forward = true, offset = 100.0, extent = 1000.0, hasPrevious = true))
        assertEquals(NovelMove.Scroll, NovelPageStep.scrolled(forward = true, offset = 998.0, extent = 1000.0, hasPrevious = true))
        assertEquals(NovelMove.Chapter, NovelPageStep.scrolled(forward = true, offset = 999.0, extent = 1000.0, hasPrevious = true))
        assertEquals(NovelMove.Chapter, NovelPageStep.scrolled(forward = true, offset = 1000.0, extent = 1000.0, hasPrevious = true))
    }

    @Test
    fun `text that fits is at its end`() {
        assertEquals(NovelMove.Chapter, NovelPageStep.scrolled(forward = true, offset = 0.0, extent = 0.0, hasPrevious = false))
    }

    @Test
    fun `a scrolling step back moves until the top and then backs into the chapter before`() {
        assertEquals(NovelMove.Scroll, NovelPageStep.scrolled(forward = false, offset = 5.0, extent = 1000.0, hasPrevious = false))
        assertEquals(NovelMove.Chapter, NovelPageStep.scrolled(forward = false, offset = 0.0, extent = 1000.0, hasPrevious = true))
        assertEquals(NovelMove.Nothing, NovelPageStep.scrolled(forward = false, offset = 0.0, extent = 1000.0, hasPrevious = false))
    }
}
