package moe.boundless.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class SeriesRefTest {
    @Test
    fun `the same title in two sources is two series`() {
        assertNotEquals(SeriesRef("a", "1"), SeriesRef("b", "1"))
    }

    @Test
    fun `a chapter knows its series`() {
        val series = SeriesRef("a", "1")

        assertEquals(series, ChapterRef(series, "c9").series)
    }
}
