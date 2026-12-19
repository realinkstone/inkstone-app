package moe.boundless.feature.series.chapters

import moe.boundless.core.model.SourceChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A chapter the way the Dart tests write one: `Chapter 12` unless a name is given. */
internal fun ch(
    id: String,
    number: Double,
    scanlator: String? = null,
    name: String = "Chapter ${number.toString().removeSuffix(".0")}",
): SourceChapter = SourceChapter(id = id, name = name, number = number, timeEpochMillis = null, scanlator = scanlator, volume = null)

private fun filter(
    chapters: List<SourceChapter>,
    order: List<Int> = chapters.indices.toList(),
    read: Set<String> = emptySet(),
    resumeIndex: Int? = null,
    hideRead: Boolean = false,
    merge: Boolean = false,
    mergeWhole: Boolean = false,
    resumeWinsGroup: Boolean = true,
    query: String = "",
    scanlator: String? = null,
): List<Int> =
    filterChapterIndices(
        chapters = chapters,
        order = order,
        isRead = { it.id in read },
        resumeIndex = resumeIndex,
        hideRead = hideRead,
        mergeDuplicates = merge,
        mergeWholeNumbers = mergeWhole,
        resumeWinsGroup = resumeWinsGroup,
        query = query,
        scanlator = scanlator,
    )

class ChapterListFilterTest {
    private val ten = (1..10).map { ch("c$it", it.toDouble()) }
    private val allRead = (1..10).map { "c$it" }.toSet()

    // Hide read

    @Test
    fun `hide read with the current chapter at the start hides nothing`() {
        assertEquals((0..9).toList(), filter(ten, hideRead = true, read = allRead, resumeIndex = 0))
    }

    @Test
    fun `hide read with the current chapter in the middle hides the earlier read ones`() {
        val read = setOf("c1", "c2", "c3", "c4", "c5", "c9")

        // Resume at chapter 6: c1 to c5 go, the read c9 after it stays.
        assertEquals(listOf(5, 6, 7, 8, 9), filter(ten, hideRead = true, read = read, resumeIndex = 5))
    }

    @Test
    fun `hide read with the current chapter at the end leaves only it`() {
        assertEquals(listOf(9), filter(ten, hideRead = true, read = allRead, resumeIndex = 9))
    }

    @Test
    fun `hide read keeps the current chapter even when it is read`() {
        assertEquals(listOf(4, 5, 6, 7, 8, 9), filter(ten, hideRead = true, read = allRead, resumeIndex = 4))
    }

    @Test
    fun `hide read keeps unread chapters before the resume target`() {
        assertEquals(listOf(1, 3, 4, 5, 6, 7, 8, 9), filter(ten, hideRead = true, read = setOf("c1", "c3"), resumeIndex = 5))
    }

    @Test
    fun `hide read works on a newest first display order and keeps that order`() {
        val order = (0..9).map { 9 - it }

        assertEquals(
            listOf(9, 8, 7, 6, 5, 4, 3),
            filter(ten, order = order, hideRead = true, read = setOf("c1", "c2", "c3"), resumeIndex = 3),
        )
    }

    @Test
    fun `hide read in a source order that is not number order still hides by number`() {
        val shuffled = listOf(ch("c3", 3.0), ch("c1", 1.0), ch("c2", 2.0))

        assertEquals(listOf(0), filter(shuffled, hideRead = true, read = setOf("c1", "c2"), resumeIndex = 0))
    }

    @Test
    fun `hide read without a resume target hides every read chapter`() {
        assertEquals((2..9).toList(), filter(ten, hideRead = true, read = setOf("c1", "c2")))
    }

    @Test
    fun `hide read with a resume index outside the list hides every read chapter`() {
        assertEquals((2..9).toList(), filter(ten, hideRead = true, read = setOf("c1", "c2"), resumeIndex = 99))
    }

    @Test
    fun `hide read off leaves everything`() {
        assertEquals(10, filter(ten, read = allRead, resumeIndex = 5).size)
    }

    // Merge duplicates

    private val dupes =
        listOf(
            ch("a1", 1.0),
            ch("a2", 2.0, scanlator = "Alpha"),
            ch("b2", 2.0, scanlator = "Beta"),
            ch("a3", 3.0),
        )

    @Test
    fun `merge keeps the last occurrence in reading order`() {
        assertEquals(listOf(0, 2, 3), filter(dupes, merge = true))
    }

    @Test
    fun `merge does not flip a tie when the display order is reversed`() {
        assertEquals(listOf(3, 2, 0), filter(dupes, order = listOf(3, 2, 1, 0), merge = true))
    }

    @Test
    fun `merge in a source order that is not sorted still resolves by position`() {
        val unsorted = listOf(ch("b2", 2.0), ch("a3", 3.0), ch("a2", 2.0))

        assertEquals(listOf(1, 2), filter(unsorted, merge = true))
    }

    @Test
    fun `merge never collapses chapters with number zero`() {
        val unnumbered = listOf(ch("p", 0.0, name = "Prologue"), ch("e", 0.0, name = "Extra"), ch("c1", 1.0))

        assertEquals(listOf(0, 1, 2), filter(unnumbered, merge = true))
    }

    @Test
    fun `merge with a group chip makes that group win`() {
        assertEquals(listOf(1), filter(dupes, merge = true, scanlator = "Alpha"))
    }

    @Test
    fun `merge lets the resume target represent its own group`() {
        assertEquals(listOf(0, 1, 3), filter(dupes, merge = true, resumeIndex = 1))
    }

    @Test
    fun `merge does not favor the resume target when asked not to`() {
        assertEquals(listOf(0, 2, 3), filter(dupes, merge = true, resumeIndex = 1, resumeWinsGroup = false))
    }

    @Test
    fun `a resume target outside the matching chapters changes nothing in the merge`() {
        // The group chip leaves only b2, so the resume target a2 is not among the matching chapters.
        assertEquals(listOf(2), filter(dupes, merge = true, scanlator = "Beta", resumeIndex = 1))
    }

    @Test
    fun `whole number merging groups a number with its sub chapters`() {
        val subs = listOf(ch("x5", 5.0), ch("x51", 5.1), ch("y6", 6.0), ch("y61", 6.1))

        assertEquals(listOf(0, 2), filter(subs, mergeWhole = true))
        assertEquals(listOf(0, 1, 2, 3), filter(subs, merge = true))
    }

    @Test
    fun `whole number merging falls back to the last sub release`() {
        assertEquals(listOf(1), filter(listOf(ch("a", 7.1), ch("b", 7.2)), mergeWhole = true))
    }

    @Test
    fun `duplicate detection and the canonical indices agree`() {
        assertTrue(hasDuplicateChapters(dupes))
        assertFalse(hasDuplicateChapters(ten))
        assertEquals(setOf(0, 2, 3), canonicalChapterIndices(dupes))
    }

    // Query

    private val named =
        listOf(
            ch("1", 1.0, name = "The Beginning"),
            ch("2", 12.0, name = "Ch. 12 - Rematch"),
            ch("3", 12.5, name = "Side story"),
            ch("4", 120.0, name = "The End"),
        )

    @Test
    fun `a query matches by name ignoring case`() {
        assertEquals(listOf(0), filter(named, query = "beginning"))
    }

    @Test
    fun `a query matches an exact number and not every number that contains it`() {
        assertEquals(listOf(1), filter(named, query = "12"))
        assertEquals(listOf(2), filter(named, query = "12.5"))
    }

    @Test
    fun `a blank query matches everything`() {
        assertEquals(4, filter(named, query = "   ").size)
    }

    // Group chip and scanlators

    private val grouped =
        listOf(
            ch("1", 1.0, scanlator = "Alpha"),
            ch("2", 2.0, scanlator = "Beta"),
            ch("3", 3.0, scanlator = " Alpha "),
            ch("4", 4.0),
        )

    @Test
    fun `a group chip limits the list to one group`() {
        assertEquals(listOf(0, 2), filter(grouped, scanlator = "Alpha"))
    }

    @Test
    fun `scanlators are listed by size and blanks are ignored`() {
        assertEquals(listOf("Alpha", "Beta"), chapterScanlators(grouped))
        assertTrue(chapterScanlators(listOf(ch("1", 1.0))).isEmpty())
        assertTrue(chapterScanlators(listOf(ch("1", 1.0, scanlator = "  "))).isEmpty())
    }

    @Test
    fun `scanlators of the same size are listed by name ignoring case`() {
        val tied = listOf(ch("1", 1.0, scanlator = "beta"), ch("2", 2.0, scanlator = "Alpha"), ch("3", 3.0, scanlator = "Gamma"))

        assertEquals(listOf("Alpha", "beta", "Gamma"), chapterScanlators(tied))
    }

    // Filters together and numbers

    @Test
    fun `the filters combine`() {
        val chapters =
            (1..6).map { ch("c$it", it.toDouble(), scanlator = if (it % 2 == 0) "Even" else "Odd") } +
                ch("c4b", 4.0, scanlator = "Even")

        // Hide read drops c1 and c2 before the resume target c4, the group keeps the even ones, merge keeps one c4.
        val kept = filter(chapters, hideRead = true, read = setOf("c1", "c2"), resumeIndex = 3, scanlator = "Even", merge = true)

        assertEquals(listOf(3, 5), kept)
    }

    @Test
    fun `a chapter number drops a trailing zero`() {
        assertEquals("12", chapterNumberText(12.0))
        assertEquals("12.5", chapterNumberText(12.5))
        assertEquals("0", chapterNumberText(0.0))
        assertEquals("120", chapterNumberText(120.0))
    }

    @Test
    fun `a chapter number that is not finite prints as it is`() {
        assertEquals("NaN", chapterNumberText(Double.NaN))
        assertEquals("Infinity", chapterNumberText(Double.POSITIVE_INFINITY))
    }

    @Test
    fun `reading order is by number and keeps source order on a tie`() {
        val chapters = listOf(ch("a", 3.0), ch("b", 1.0), ch("c", 2.0), ch("d", 1.0))

        assertEquals(listOf(1, 3, 2, 0), readingOrder(chapters))
    }
}
