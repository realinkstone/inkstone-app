package moe.boundless.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChapterRangeTest {
    private fun ch(
        id: String,
        number: Double,
        name: String = "",
        time: Long? = null,
    ) = SourceChapter(id = id, name = name, number = number, timeEpochMillis = time, scanlator = null, volume = null)

    @Test
    fun `numbers decide the order whichever way the source listed them`() {
        val newestFirst = listOf(ch("c4", 4.0), ch("c3", 3.0), ch("c2", 2.0), ch("c1", 1.0))

        assertEquals(listOf("c1", "c2", "c3"), ChapterRange.idsThrough(newestFirst, "c3"))
        assertEquals(listOf("c1"), ChapterRange.idsThrough(newestFirst, "c1"))
    }

    @Test
    fun `a tie keeps the source order`() {
        val tied = listOf(ch("a", 2.0), ch("b", 2.0), ch("c", 1.0))

        assertEquals(listOf("c", "a"), ChapterRange.idsThrough(tied, "a"))
    }

    @Test
    fun `a source with no numbers is read from the numbers in the names`() {
        val newestFirst =
            listOf(
                ch("c369", 0.0, "Chapter 369 - The Gate"),
                ch("c368", 0.0, "Chapter 368 - The Key"),
                ch("c367", 0.0, "Chapter 367.5 - Between"),
                ch("c366", 0.0, "Chapter 366"),
            )

        assertEquals(listOf("c366", "c367", "c368"), ChapterRange.idsThrough(newestFirst, "c368"))
        assertEquals(listOf("c3", "c2"), ChapterRange.idsThrough(listOf(ch("c3", 0.0, "Ep 3"), ch("c2", 0.0, "Ep 2")), "c3")?.reversed())
    }

    @Test
    fun `with no numbers anywhere the release times decide`() {
        val newestFirst = listOf(ch("new", 0.0, "Gate", 300), ch("mid", 0.0, "Key", 200), ch("old", 0.0, "Start", 100))

        assertEquals(listOf("old", "mid"), ChapterRange.idsThrough(newestFirst, "mid"))
    }

    @Test
    fun `when nothing tells the order the source's own is kept`() {
        val plain = listOf(ch("a", 0.0, "Prologue"), ch("b", 0.0, "Intro"), ch("c", 0.0, "Finale"))

        assertEquals(listOf("a", "b"), ChapterRange.idsThrough(plain, "b"))
    }

    @Test
    fun `a chapter the list does not hold has no range`() {
        assertNull(ChapterRange.idsThrough(listOf(ch("a", 1.0)), "zzz"))
        assertNull(ChapterRange.idsThrough(emptyList(), "a"))
    }

    @Test
    fun `the number in a name is the first one written`() {
        assertEquals(369.0, ChapterRange.nameNumber("Chapter 369 - 367 Adm"))
        assertEquals(12.5, ChapterRange.nameNumber("Ch. 12.5"))
        assertNull(ChapterRange.nameNumber("Prologue"))
    }
}
