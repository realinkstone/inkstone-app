package moe.boundless.feature.series.chapters

import moe.boundless.core.model.SourceChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

private fun timed(
    id: String,
    time: Long?,
): SourceChapter = ch(id, 1.0).copy(timeEpochMillis = time)

class DisplayOrderAndDatesTest {
    @Test
    fun `display order of a comic goes by number and a novel keeps the source order`() {
        val source = listOf(ch("a", 3.0), ch("b", 1.0), ch("c", 2.0))

        assertEquals(listOf(1, 2, 0), displayOrder(source, newestFirst = false, isNovel = false))
        assertEquals(listOf(0, 2, 1), displayOrder(source, newestFirst = true, isNovel = false))
        assertEquals(listOf(0, 1, 2), displayOrder(source, newestFirst = true, isNovel = true))
    }

    @Test
    fun `a fresh list keeps the dates the earlier copy had`() {
        val fresh = listOf(timed("a", null), timed("b", null), timed("c", 7L))
        val known = listOf(timed("a", 100L), timed("c", 200L))

        val merged = keepKnownTimes(fresh, known)

        assertEquals(listOf(100L, null, 7L), merged.map { it.timeEpochMillis })
    }

    @Test
    fun `a fresh list with no earlier copy is left as it is`() {
        val fresh = listOf(timed("a", null))

        assertSame(fresh, keepKnownTimes(fresh, null))
        assertSame(fresh, keepKnownTimes(fresh, listOf(timed("a", null))))
    }

    @Test
    fun `dates apply by chapter id and an unknown id changes nothing`() {
        val chapters = listOf(timed("a", null), timed("b", 5L))

        val updated = withDates(chapters, mapOf("a" to 10L, "b" to 6L, "zzz" to 99L))

        assertEquals(listOf(10L, 6L), updated?.map { it.timeEpochMillis })
        assertNull(withDates(chapters, mapOf("zzz" to 99L)))
        assertNull(withDates(chapters, mapOf("b" to 5L)))
        assertNull(withDates(chapters, emptyMap()))
    }
}
