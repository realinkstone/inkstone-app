package moe.boundless.feature.series.chapters

import moe.boundless.core.model.SourceChapter
import moe.boundless.feature.series.library.anchorAt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val five = (1..5).map { ch("c$it", it.toDouble()) }

private fun pick(
    chapters: List<SourceChapter> = five,
    id: String = "c3",
    number: Double? = 3.0,
    label: String = "Chapter 3",
    progress: Double = 0.4,
    read: Set<String> = emptySet(),
): ResumePick? = resumePick(chapters, anchorAt(id, number, label, progress)) { it in read }

/** The Continue button over the cases of the Flutter `resume_resolver_test` that the series page meets. */
class ResumePickTest {
    @Test
    fun `a saved chapter that is in the list is a continue at its saved position`() {
        val found = pick(progress = 0.4)

        assertEquals(2, found?.index)
        assertEquals(true, found?.isContinue)
        assertEquals(0.4, found?.progressFraction)
        assertNull(found?.undecided)
    }

    @Test
    fun `a renumbered source is found by the chapter number and keeps the position`() {
        val renumbered = (1..5).map { ch("new$it", it.toDouble()) }

        val found = pick(chapters = renumbered, id = "c3", number = 3.0)

        assertEquals(2, found?.index)
        assertEquals(true, found?.isContinue)
        assertEquals(0.4, found?.progressFraction)
    }

    @Test
    fun `on repeated numbers the same label wins and else the last release`() {
        val repeated = listOf(ch("a", 3.0, name = "Chapter 3 (Scan A)"), ch("b", 3.0, name = "Chapter 3 (Scan B)"))

        assertEquals(0, pick(chapters = repeated, id = "gone", number = 3.0, label = "Chapter 3 (Scan A)")?.index)
        assertEquals(1, pick(chapters = repeated, id = "gone", number = 3.0, label = "Chapter ?")?.index)
    }

    @Test
    fun `a unique label opens the chapter from the top even when the saved one was finished`() {
        val named = listOf(ch("p", 0.0, name = "Prologue"), ch("q", 1.0))

        val found = pick(chapters = named, id = "gone", number = null, label = "prologue", progress = 1.0)

        assertEquals(0, found?.index)
        assertEquals(0.0, found?.progressFraction)
        assertEquals(true, found?.isContinue)
        assertNull(found?.undecided)
    }

    @Test
    fun `a label that several chapters share is undecided and offers them`() {
        val named = listOf(ch("p", 0.0, name = "Extra"), ch("q", 0.0, name = "Extra"), ch("r", 1.0))

        val found = assertNotNull(pick(chapters = named, id = "gone", number = null, label = "Extra"))

        val undecided = assertNotNull(found.undecided)
        assertEquals(listOf(0, 1), undecided.candidates)
        assertNull(undecided.nearest)
        assertEquals("Extra", undecided.savedLabel)
        assertEquals(true, found.isContinue)
        assertEquals(0, found.index)
        assertEquals(0.0, found.progressFraction)
    }

    @Test
    fun `a chapter nothing matches is undecided and the closest by number is the guess`() {
        val sparse = listOf(ch("a", 10.0), ch("b", 20.0))

        val found = assertNotNull(pick(chapters = sparse, id = "gone", number = 18.0, label = "Gone"))

        val undecided = assertNotNull(found.undecided)
        assertTrue(undecided.candidates.isEmpty())
        assertEquals(1, undecided.nearest)
        assertEquals(1, found.index)
        assertEquals(true, found.isContinue)
    }

    @Test
    fun `a chapter nothing matches and no number guesses the lowest numbered chapter`() {
        val found = assertNotNull(pick(chapters = listOf(ch("a", 7.0), ch("b", 2.0)), id = "gone", number = null, label = "Gone"))

        assertNotNull(found.undecided)
        assertEquals(1, found.index)
    }

    @Test
    fun `a finished chapter continues at the next one from the top`() {
        val found = pick(progress = 1.0)

        assertEquals(3, found?.index)
        assertEquals(0.0, found?.progressFraction)
        assertEquals(true, found?.isContinue)
    }

    @Test
    fun `a chapter marked read with no recorded progress counts as finished`() {
        val found = pick(progress = 0.0, read = setOf("c3"))

        assertEquals(3, found?.index)
    }

    @Test
    fun `a read chapter left halfway continues halfway`() {
        val found = pick(progress = 0.5, read = setOf("c3"))

        assertEquals(2, found?.index)
        assertEquals(0.5, found?.progressFraction)
    }

    @Test
    fun `the last chapter finished stays on it`() {
        val found = pick(id = "c5", number = 5.0, label = "Chapter 5", progress = 1.0)

        assertEquals(4, found?.index)
        assertEquals(1.0, found?.progressFraction)
    }

    @Test
    fun `advancing goes by chapter number and not by list position`() {
        val found = pick(chapters = five.reversed(), progress = 1.0)

        assertEquals("c4", five.reversed()[found!!.index].id)
    }

    @Test
    fun `with no history the reader starts at the lowest numbered chapter`() {
        val found = resumePick(listOf(ch("a", 3.0), ch("b", 1.0), ch("c", 2.0)), anchor = null) { false }

        assertEquals(1, found?.index)
        assertEquals(false, found?.isContinue)
        assertEquals(0.0, found?.progressFraction)
        assertNull(found?.undecided)
    }

    @Test
    fun `with no history a tie starts at the first of them in the source order`() {
        val found = resumePick(listOf(ch("late", 4.0), ch("first", 1.0), ch("second", 1.0)), anchor = null) { false }

        assertEquals(1, found?.index)
    }

    @Test
    fun `an empty list has nothing to resume`() {
        assertNull(pick(chapters = emptyList()))
        assertNull(resumePick(emptyList(), anchor = null) { false })
    }

    // The question

    @Test
    fun `the question of an ambiguous label lists only the chapters it matched`() {
        val named = listOf(ch("p", 0.0, name = "Extra"), ch("q", 0.0, name = "Extra"), ch("r", 1.0))
        val undecided = assertNotNull(pick(chapters = named, id = "gone", number = null, label = "Extra")?.undecided)

        val question = chapterChoices("A Series", undecided, named)

        assertEquals("A Series", question.seriesTitle)
        assertEquals("Extra", question.savedLabel)
        assertTrue(question.ambiguous)
        assertEquals(listOf("p", "q"), question.choices.map { it.chapterId })
        assertNull(question.highlightChapterId)
    }

    @Test
    fun `the question of a missing chapter lists the whole list and highlights the closest`() {
        val sparse = listOf(ch("a", 10.0), ch("b", 20.0), ch("c", 30.0))
        val undecided = assertNotNull(pick(chapters = sparse, id = "gone", number = 18.0, label = "Gone Chapter")?.undecided)

        val question = chapterChoices("A Series", undecided, sparse)

        assertFalse(question.ambiguous)
        assertEquals("Gone Chapter", question.savedLabel)
        assertEquals(listOf("a", "b", "c"), question.choices.map { it.chapterId })
        assertEquals("b", question.highlightChapterId)
    }

    @Test
    fun `the question names an unnamed chapter by its place in reading order`() {
        val unnamed = listOf(ch("b", 2.0, name = ""), ch("a", 1.0, name = ""), ch("c", 3.0, name = "Three (Locked, unlocks in 1h)"))
        val undecided = assertNotNull(pick(chapters = unnamed, id = "gone", number = null, label = "Gone")?.undecided)

        val titles = chapterChoices("A Series", undecided, unnamed).choices.associate { it.chapterId to it.title }

        assertEquals("Chapter 2", titles.getValue("b"))
        assertEquals("Chapter 1", titles.getValue("a"))
        assertEquals("Three", titles.getValue("c"))
    }
}
