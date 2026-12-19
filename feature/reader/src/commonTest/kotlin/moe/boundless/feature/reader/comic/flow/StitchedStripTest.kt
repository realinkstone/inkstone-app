package moe.boundless.feature.reader.comic.flow

import kotlin.test.Test
import kotlin.test.assertEquals

/** The divider text and the chapter in view of a stitched strip (the Flutter `_buildStripDivider` and `_updateCurrentStripChapter`). */
class StitchedStripTest {
    @Test
    fun `the divider names the chapter that ended and the one that follows`() {
        assertEquals("End of Chapter 4. Now: Chapter 5.", StitchedStrip.dividerText("Chapter 4", "Chapter 5"))
        assertEquals("End of . Now: .", StitchedStrip.dividerText("", ""))
    }

    @Test
    fun `the chapter in view is the last whose top has reached the viewport top`() {
        val tops = listOf(0.0, 3000.0, 6500.0)

        assertEquals(0, StitchedStrip.chapterInView(tops, viewportTop = 0.0))
        assertEquals(0, StitchedStrip.chapterInView(tops, viewportTop = 2000.0))
        assertEquals(1, StitchedStrip.chapterInView(tops, viewportTop = 3000.0))
        assertEquals(1, StitchedStrip.chapterInView(tops, viewportTop = 6000.0))
        assertEquals(2, StitchedStrip.chapterInView(tops, viewportTop = 9000.0))
    }

    @Test
    fun `a top one point below the edge still counts and two do not`() {
        val tops = listOf(0.0, 3000.0)

        assertEquals(1, StitchedStrip.chapterInView(tops, viewportTop = 2999.0))
        assertEquals(0, StitchedStrip.chapterInView(tops, viewportTop = 2998.5))
    }

    @Test
    fun `the first chapter is in view before any has reached the top and an empty strip answers zero`() {
        assertEquals(0, StitchedStrip.chapterInView(listOf(400.0, 3000.0), viewportTop = 0.0))
        assertEquals(0, StitchedStrip.chapterInView(emptyList(), viewportTop = 100.0))
    }

    @Test
    fun `a chapter runs from its top to the next top less the viewport and the last to the end of the strip`() {
        val tops = listOf(0.0, 3000.0, 6500.0)

        assertEquals(StripChapterRange(start = 0.0, extent = 2200.0), StitchedStrip.chapterRange(tops, 0, total = 9000.0, shown = 800.0))
        assertEquals(StripChapterRange(start = 3000.0, extent = 2700.0), StitchedStrip.chapterRange(tops, 1, total = 9000.0, shown = 800.0))
        assertEquals(StripChapterRange(start = 6500.0, extent = 1700.0), StitchedStrip.chapterRange(tops, 2, total = 9000.0, shown = 800.0))
    }

    @Test
    fun `a chapter shorter than the viewport has no extent and a strip of one chapter has no range`() {
        assertEquals(0.0, StitchedStrip.chapterRange(listOf(0.0, 500.0), 0, total = 4000.0, shown = 800.0)?.extent)
        assertEquals(null, StitchedStrip.chapterRange(listOf(0.0), 0, total = 4000.0, shown = 800.0))
        assertEquals(null, StitchedStrip.chapterRange(listOf(0.0, 3000.0), 5, total = 4000.0, shown = 800.0))
    }
}
