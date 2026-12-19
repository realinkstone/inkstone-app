package moe.boundless.desktop.ui.reader.comic

import kotlin.test.Test
import kotlin.test.assertEquals

class StripChaptersTest {
    @Test
    fun `the first chapter is in view until another reaches the top`() {
        assertEquals(0, StripChapters.inView(listOf(0.0, 5000.0), 100.0))
        assertEquals(0, StripChapters.inView(listOf(0.0, 5000.0), 4998.0))
    }

    @Test
    fun `a chapter whose first page just reached the top edge counts`() {
        assertEquals(1, StripChapters.inView(listOf(0.0, 5000.0), 5000.0))
        assertEquals(1, StripChapters.inView(listOf(0.0, 5000.0), 4999.5))
    }

    @Test
    fun `the last chapter with its top above the viewport top is the one in view`() {
        assertEquals(2, StripChapters.inView(listOf(0.0, 5000.0, 9000.0), 9500.0))
        assertEquals(1, StripChapters.inView(listOf(0.0, 5000.0, 9000.0), 8000.0))
    }

    @Test
    fun `an empty list answers the first chapter`() {
        assertEquals(0, StripChapters.inView(emptyList(), 300.0))
    }
}
