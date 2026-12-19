package moe.boundless.core.model.library

import moe.boundless.core.model.SourceChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A port of `resume_resolver_test.dart`, case for case. */
class ResumeResolverTest {
    private fun ch(
        id: String,
        number: Double,
        name: String = "Chapter ${if (number % 1.0 == 0.0) number.toInt().toString() else number.toString()}",
    ) = SourceChapter(id = id, name = name, number = number, timeEpochMillis = null, scanlator = null, volume = null)

    private fun anchor(
        chapterId: String = "c3",
        number: Double? = 3.0,
        label: String = "Chapter 3",
        progress: Double = 0.5,
    ) = ReadingAnchor(
        chapterId = chapterId,
        chapterNumber = number,
        chapterLabel = label,
        chapterIndex = 0,
        progressFraction = progress,
        timestampEpochMillis = 1L,
    )

    private val chapters = (1..5).map { ch("c$it", it.toDouble()) }

    private val never: (String) -> Boolean = { false }

    @Test
    fun `finds the chapter by its stable id first`() {
        val r = ResumeResolver.resolve(listOf(ch("x", 9.0), ch("c3", 3.0)), chapterId = "c3", number = 9.0, label = "Chapter 9")

        assertEquals(1, r.index)
        assertEquals(ChapterMatch.Id, r.match)
        assertTrue(r.keepsProgress)
    }

    @Test
    fun `falls back to the chapter number when the id is gone`() {
        val renumbered = (1..5).map { ch("new$it", it.toDouble()) }

        val r = ResumeResolver.resolve(renumbered, chapterId = "c3", number = 3.0)

        assertEquals(2, r.index)
        assertEquals(ChapterMatch.Number, r.match)
        assertTrue(r.keepsProgress)
    }

    @Test
    fun `on duplicate numbers the same label wins else the last release`() {
        val dupes = listOf(ch("a", 3.0, "Chapter 3 (Scan A)"), ch("b", 3.0, "Chapter 3 (Scan B)"))

        assertEquals(0, ResumeResolver.resolve(dupes, chapterId = "gone", number = 3.0, label = "Chapter 3 (Scan A)").index)
        assertEquals(1, ResumeResolver.resolve(dupes, chapterId = "gone", number = 3.0).index)
    }

    @Test
    fun `number zero and null are unknown and never matched`() {
        val list = listOf(ch("z", 0.0, "Prologue"), ch("c1", 1.0))

        val r = ResumeResolver.resolve(list, chapterId = "gone", number = 0.0)

        assertFalse(r.resolved)
        assertEquals(ChapterMatch.None, r.match)
    }

    @Test
    fun `falls back to a unique label and does not keep the position`() {
        val list = listOf(ch("p", 0.0, "Epilogue"), ch("q", 0.0, "Prologue"))

        val r = ResumeResolver.resolve(list, chapterId = "gone", number = null, label = "prologue")

        assertEquals(1, r.index)
        assertEquals(ChapterMatch.Label, r.match)
        assertFalse(r.keepsProgress)
    }

    @Test
    fun `an ambiguous label lists its candidates instead of guessing`() {
        val list = listOf(ch("p", 0.0, "Extra"), ch("q", 0.0, "Extra"), ch("r", 1.0))

        val r = ResumeResolver.resolve(list, chapterId = "gone", label = "Extra")

        assertFalse(r.resolved)
        assertTrue(r.ambiguous)
        assertEquals(listOf(0, 1), r.candidates)
    }

    @Test
    fun `never trusts the raw index of a row that had an id`() {
        val r = ResumeResolver.resolve(chapters, chapterId = "gone", number = 42.0, label = "Nothing like it", legacyIndex = 1)

        assertFalse(r.resolved)
        assertEquals(ChapterMatch.None, r.match)
    }

    @Test
    fun `a row recorded before ids existed still uses its index`() {
        val r = ResumeResolver.resolve(chapters, chapterId = null, number = null, label = "Nothing like it", legacyIndex = 99)

        assertEquals(4, r.index)
        assertEquals(ChapterMatch.LegacyIndex, r.match)
    }

    @Test
    fun `reports the nearest chapter by number when nothing matches`() {
        val r = ResumeResolver.resolve(listOf(ch("a", 10.0), ch("b", 20.0)), chapterId = "gone", number = 18.0, label = "Gone")

        assertFalse(r.resolved)
        assertEquals(1, r.nearest)
    }

    @Test
    fun `an empty chapter list resolves nothing`() {
        assertFalse(ResumeResolver.resolve(emptyList(), chapterId = "c3").resolved)
    }

    @Test
    fun `resumes mid chapter at the saved position`() {
        val t = ResumeResolver.resumeTarget(anchor(progress = 0.4), chapters, never)

        assertEquals(2, t.index)
        assertEquals(0.4, t.progressFraction)
        assertFalse(t.advanced)
    }

    @Test
    fun `a finished chapter resumes at the next one from the top`() {
        val t = ResumeResolver.resumeTarget(anchor(progress = 1.0), chapters, never)

        assertEquals(3, t.index)
        assertEquals(0.0, t.progressFraction)
        assertTrue(t.advanced)
    }

    @Test
    fun `a chapter marked read with no recorded progress counts as finished`() {
        val t = ResumeResolver.resumeTarget(anchor(progress = 0.0), chapters) { it == "c3" }

        assertEquals(3, t.index)
        assertTrue(t.advanced)
    }

    @Test
    fun `a read chapter left halfway resumes halfway`() {
        val t = ResumeResolver.resumeTarget(anchor(progress = 0.5), chapters) { it == "c3" }

        assertEquals(2, t.index)
        assertEquals(0.5, t.progressFraction)
    }

    @Test
    fun `the last chapter finished stays on it`() {
        val t = ResumeResolver.resumeTarget(anchor(chapterId = "c5", number = 5.0, progress = 1.0), chapters, never)

        assertEquals(4, t.index)
        assertFalse(t.advanced)
    }

    @Test
    fun `advances by chapter number and not by list position`() {
        val newestFirst = chapters.reversed()

        val t = ResumeResolver.resumeTarget(anchor(progress = 1.0), newestFirst, never)

        assertEquals("c4", newestFirst[t.index!!].id)
    }

    @Test
    fun `a label match opens the chapter from the top and never advances`() {
        val list = listOf(ch("p", 0.0, "Prologue"), ch("q", 1.0))

        val t = ResumeResolver.resumeTarget(anchor(chapterId = "gone", number = null, label = "Prologue", progress = 1.0), list, never)

        assertEquals(0, t.index)
        assertEquals(0.0, t.progressFraction)
        assertFalse(t.advanced)
    }

    @Test
    fun `an unresolved entry has no index but offers the closest chapter`() {
        val t = ResumeResolver.resumeTarget(anchor(chapterId = "gone", number = 4.5, label = "Gone"), chapters, never)

        assertFalse(t.resolved)
        assertNotNull(t.nearest)
    }

    @Test
    fun `the explicit open is exactly the saved chapter even when it was finished`() {
        val t = ResumeResolver.openTarget(anchor(progress = 1.0), chapters)

        assertEquals(2, t.index)
        assertEquals(1.0, t.progressFraction)
        assertFalse(t.advanced)
    }

    @Test
    fun `the explicit open of a label match starts from the top`() {
        val t = ResumeResolver.openTarget(anchor(chapterId = "gone", number = null, label = "Chapter 4"), listOf(ch("p", 0.0, "Chapter 4")))

        assertEquals(0, t.index)
        assertEquals(0.0, t.progressFraction)
    }

    @Test
    fun `normalizing a label ignores case punctuation and spacing`() {
        assertEquals("chapter 3 the end", ResumeResolver.normalizeLabel("  Chapter-3: The  End! "))
        assertEquals("", ResumeResolver.normalizeLabel(" ?! "))
    }

    @Test
    fun `a position is finished near the end or when marked read at an edge`() {
        assertTrue(ResumeResolver.isFinishedPosition(0.98, markedRead = false))
        assertFalse(ResumeResolver.isFinishedPosition(0.97, markedRead = false))
        assertTrue(ResumeResolver.isFinishedPosition(0.0, markedRead = true))
        assertFalse(ResumeResolver.isFinishedPosition(0.5, markedRead = true))
    }

    @Test
    fun `the next chapter is the smallest higher number`() {
        val list = listOf(ch("a", 1.0), ch("b", 3.0), ch("c", 2.0), ch("d", 3.5))

        assertEquals(2, ResumeResolver.nextChapterIndex(list, 0))
        assertEquals(3, ResumeResolver.nextChapterIndex(list, 1))
        assertNull(ResumeResolver.nextChapterIndex(list, 3))
    }

    @Test
    fun `a history row shows a finished chapter as complete whatever was saved`() {
        assertEquals(1.0, ResumeResolver.shownProgress(0.0, markedRead = true))
        assertEquals(1.0, ResumeResolver.shownProgress(0.02, markedRead = true))
        assertEquals(1.0, ResumeResolver.shownProgress(0.99, markedRead = false))
    }

    @Test
    fun `a history row keeps the saved position otherwise`() {
        assertEquals(0.0, ResumeResolver.shownProgress(0.0, markedRead = false))
        assertEquals(0.33, ResumeResolver.shownProgress(0.33, markedRead = true))
        assertEquals(1.0, ResumeResolver.shownProgress(1.7, markedRead = false))
        assertEquals(0.0, ResumeResolver.shownProgress(-0.2, markedRead = false))
    }
}
