package moe.boundless.feature.series.chapters

import moe.boundless.core.model.SourceChapter
import moe.boundless.feature.series.library.anchorAt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun thirty(): List<SourceChapter> = (1..30).map { ch("c$it", it.toDouble()) }

private fun input(
    chapters: List<SourceChapter> = thirty(),
    isNovel: Boolean = false,
    read: Set<String> = emptySet(),
    resume: String? = null,
    progress: Map<String, Double> = emptyMap(),
    hideRead: Boolean = false,
    merge: Boolean = false,
    newestFirst: Boolean = false,
    query: String = "",
    scanlator: String? = null,
): ChapterListInput =
    ChapterListInput(
        chapters = chapters,
        isNovel = isNovel,
        readIds = read,
        inProgress = progress,
        anchor = resume?.let { anchorAt(it) },
        hideRead = hideRead,
        mergeDuplicates = merge,
        newestFirst = newestFirst,
        query = query,
        scanlator = scanlator,
    )

/** The rules of the series chapter list that the Dart widget test pins, without a widget. */
class ChapterListBuilderTest {
    // Order

    @Test
    fun `oldest first lists by number ascending`() {
        val built = buildChapters(input(chapters = listOf(ch("c3", 3.0), ch("c1", 1.0), ch("c2", 2.0))))

        assertEquals(listOf("c1", "c2", "c3"), built.rows.map { it.id })
    }

    @Test
    fun `newest first is the ascending list reversed`() {
        val built = buildChapters(input(chapters = listOf(ch("c3", 3.0), ch("c1", 1.0), ch("c2", 2.0)), newestFirst = true))

        assertEquals(listOf("c3", "c2", "c1"), built.rows.map { it.id })
    }

    @Test
    fun `a tie keeps the source order going up and reverses going down`() {
        val tied = listOf(ch("a", 2.0), ch("b", 2.0), ch("c", 1.0))

        assertEquals(listOf("c", "a", "b"), buildChapters(input(chapters = tied)).rows.map { it.id })
        assertEquals(listOf("b", "a", "c"), buildChapters(input(chapters = tied, newestFirst = true)).rows.map { it.id })
    }

    @Test
    fun `a novel keeps the order the source gave and cannot be sorted`() {
        val source = listOf(ch("c3", 3.0), ch("c1", 1.0), ch("c2", 2.0))

        val built = buildChapters(input(chapters = source, isNovel = true, newestFirst = true))

        assertEquals(listOf("c3", "c1", "c2"), built.rows.map { it.id })
        assertFalse(built.canSort)
        assertTrue(buildChapters(input(chapters = source)).canSort)
    }

    // Hide read and the resume chapter

    @Test
    fun `hide read removes the earlier read rows and Continue still resumes`() {
        val built = buildChapters(input(read = (1..11).map { "c$it" }.toSet(), resume = "c12", hideRead = true))

        assertEquals(19, built.rows.size)
        assertEquals(30, built.total)
        assertEquals("c12", built.rows.first().id)
        assertTrue(built.rows.first().isResume)
        assertEquals("c12", built.resume?.chapterId)
        assertEquals(true, built.resume?.isContinue)
    }

    @Test
    fun `hide read keeps a read chapter after the resume chapter`() {
        val built = buildChapters(input(read = setOf("c1", "c2", "c20"), resume = "c5", hideRead = true))

        assertEquals((3..30).map { "c$it" }, built.rows.map { it.id }.sortedBy { it.removePrefix("c").toInt() })
        assertTrue(built.rows.any { it.id == "c20" && it.isRead })
    }

    @Test
    fun `hide read with no history drops nothing`() {
        val built = buildChapters(input(read = setOf("c3", "c4"), resume = null, hideRead = true))

        assertEquals(30, built.rows.size)
        assertEquals("c1", built.resume?.chapterId)
        assertEquals(false, built.resume?.isContinue)
    }

    @Test
    fun `hide read with a saved chapter nothing matches drops nothing and guesses the start`() {
        val built = buildChapters(input(read = setOf("c3", "c4"), resume = "gone", hideRead = true))

        assertEquals(30, built.rows.size)
        assertEquals("c1", built.resume?.chapterId)
        assertEquals(true, built.resume?.isContinue)
        assertNotNull(built.undecided)
    }

    @Test
    fun `an empty list has no rows and no resume`() {
        val built = buildChapters(input(chapters = emptyList(), hideRead = true))

        assertTrue(built.rows.isEmpty())
        assertEquals(0, built.total)
        assertNull(built.resume)
    }

    @Test
    fun `the start fallback is the lowest number and the first of a tie`() {
        val source = listOf(ch("late", 5.0), ch("first", 1.0), ch("second", 1.0))

        val built = buildChapters(input(chapters = source))

        assertEquals("first", built.resume?.chapterId)
        assertEquals(listOf(true), built.rows.filter { it.id == "first" }.map { it.isResume })
        assertEquals(listOf(false), built.rows.filter { it.id == "second" }.map { it.isResume })
    }

    // Search, count, groups

    @Test
    fun `a search narrows the list and the rows are the filtered count`() {
        val built = buildChapters(input(query = "12"))

        assertEquals(listOf("c12"), built.rows.map { it.id })
        assertEquals(30, built.total)
    }

    @Test
    fun `a search with no match leaves no rows and the total stays`() {
        val built = buildChapters(input(query = "zzz"))

        assertTrue(built.rows.isEmpty())
        assertEquals(30, built.total)
        assertEquals("c1", built.resume?.chapterId)
    }

    @Test
    fun `a group lists only when there are two or more and narrows the list`() {
        val three = listOf(ch("a", 1.0, scanlator = "Alpha"), ch("b", 2.0, scanlator = "Beta"), ch("c", 3.0, scanlator = "Beta"))

        val all = buildChapters(input(chapters = three))
        val alpha = buildChapters(input(chapters = three, scanlator = "Alpha"))

        assertEquals(listOf("Beta", "Alpha"), all.scanlators)
        assertEquals(listOf("a"), alpha.rows.map { it.id })
        assertEquals(3, alpha.total)
        assertEquals(1, buildChapters(input(chapters = listOf(ch("a", 1.0, scanlator = "Alpha")))).scanlators.size)
        assertTrue(buildChapters(input()).scanlators.isEmpty())
    }

    @Test
    fun `merge keeps the later copy of a repeated number and counts the total before it`() {
        val source =
            listOf(ch("a1", 1.0, name = "One"), ch("a2", 2.0, "Alpha", "Two Alpha"), ch("b2", 2.0, "Beta", "Two Beta"), ch("a3", 3.0))

        val built = buildChapters(input(chapters = source, merge = true))

        assertEquals(listOf("a1", "b2", "a3"), built.rows.map { it.id })
        assertEquals(4, built.total)
        assertTrue(built.hasDuplicates)
        assertFalse(buildChapters(input()).hasDuplicates)
    }

    @Test
    fun `merge lets the resume chapter represent its own group`() {
        val source = listOf(ch("a2", 2.0, "Alpha"), ch("b2", 2.0, "Beta"))

        val built = buildChapters(input(chapters = source, merge = true, resume = "a2"))

        assertEquals(listOf("a2"), built.rows.map { it.id })
    }

    // Rows

    @Test
    fun `a row carries the number text the group the volume and the read mark`() {
        val source =
            listOf(
                SourceChapter("c1", "The Start", 1.0, 1_000L, " Alpha ", " 2 "),
                SourceChapter("c2", "Half", 1.5, null, "  ", ""),
                SourceChapter("c3", "Extra", 0.0, null, null, null),
            )

        val rows = buildChapters(input(chapters = source, read = setOf("c2"))).rows.associateBy { it.id }

        assertEquals("1", rows.getValue("c1").numberText)
        assertEquals(1_000L, rows.getValue("c1").timeEpochMillis)
        assertEquals("Alpha", rows.getValue("c1").scanlator)
        assertEquals("2", rows.getValue("c1").volume)
        assertFalse(rows.getValue("c1").isRead)
        assertEquals("1.5", rows.getValue("c2").numberText)
        assertNull(rows.getValue("c2").scanlator)
        assertNull(rows.getValue("c2").volume)
        assertTrue(rows.getValue("c2").isRead)
        assertEquals("", rows.getValue("c3").numberText)
    }

    @Test
    fun `a locked chapter splits into its title and the countdown the source wrote`() {
        val source = listOf(ch("c1", 1.0, name = "Chapter 1 (Locked, unlocks in 5h 3m)"), ch("c2", 2.0, name = "Chapter 2 (Extra)"))

        val rows = buildChapters(input(chapters = source)).rows.associateBy { it.id }

        assertEquals("Chapter 1", rows.getValue("c1").title)
        assertEquals("5h 3m", rows.getValue("c1").lockedCountdown)
        assertEquals("Chapter 2 (Extra)", rows.getValue("c2").title)
        assertNull(rows.getValue("c2").lockedCountdown)
    }

    @Test
    fun `a blank name reads Chapter N by its place in reading order`() {
        val source =
            listOf(
                ch("c9", 9.0, name = "Nine"),
                ch("c1", 1.0, name = ""),
                ch("c2", 2.0, name = "   "),
                ch("c3", 3.0, name = "(Locked, unlocks in 1h)"),
            )

        val built = buildChapters(input(chapters = source, newestFirst = true))
        val titles = built.rows.associate { it.id to it.title }

        assertEquals("Chapter 1", titles.getValue("c1"))
        assertEquals("Chapter 2", titles.getValue("c2"))
        assertEquals("Chapter 3", titles.getValue("c3"))
        assertEquals("1h", built.rows.first { it.id == "c3" }.lockedCountdown)
        assertEquals("Chapter 1", buildChapters(input(chapters = source, resume = "c1")).resume?.chapterTitle)
        assertEquals("Chapter 3", buildChapters(input(chapters = source, resume = "c3")).resume?.chapterTitle)
    }

    @Test
    fun `a newest first source labels its newest chapter last`() {
        val source = listOf(ch("c3", 3.0, name = ""), ch("c2", 2.0, name = ""), ch("c1", 1.0, name = ""))

        val oldestFirst = buildChapters(input(chapters = source)).rows.map { it.title }
        val newestFirst = buildChapters(input(chapters = source, newestFirst = true)).rows.map { it.title }

        assertEquals(listOf("Chapter 1", "Chapter 2", "Chapter 3"), oldestFirst)
        assertEquals(listOf("Chapter 3", "Chapter 2", "Chapter 1"), newestFirst)
    }

    @Test
    fun `chapters with no numbers are labelled in the order the source gave`() {
        val source = listOf(ch("a", 0.0, name = ""), ch("b", 0.0, name = ""), ch("c", 0.0, name = ""))

        val built = buildChapters(input(chapters = source, isNovel = true, newestFirst = true))

        assertEquals(listOf("Chapter 1", "Chapter 2", "Chapter 3"), built.rows.map { it.title })
    }

    @Test
    fun `a repeated number is labelled in source order`() {
        val source = listOf(ch("late", 2.0, name = ""), ch("early", 2.0, name = ""), ch("one", 1.0, name = ""))

        val titles = buildChapters(input(chapters = source)).rows.associate { it.id to it.title }

        assertEquals("Chapter 1", titles.getValue("one"))
        assertEquals("Chapter 2", titles.getValue("late"))
        assertEquals("Chapter 3", titles.getValue("early"))
    }

    @Test
    fun `the resume action carries the clean title of its chapter`() {
        val source = listOf(ch("c1", 1.0, name = "One"), ch("c2", 2.0, name = "Two (Locked, unlocks in 2m)"))

        val resume = buildChapters(input(chapters = source, resume = "c2")).resume

        assertEquals("Two", resume?.chapterTitle)
        assertEquals(true, resume?.isContinue)
    }
}
