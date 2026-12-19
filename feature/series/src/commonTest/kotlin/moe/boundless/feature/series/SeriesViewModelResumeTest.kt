package moe.boundless.feature.series

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.data.testing.testChapter
import moe.boundless.feature.series.library.anchorAt
import moe.boundless.feature.series.library.readState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Continue button and the requests to open a chapter (design section 5.6). */
class SeriesViewModelResumeTest {
    private fun named(
        id: String,
        number: Double,
        name: String = "Chapter ${number.toString().removeSuffix(".0")}",
    ): SourceChapter = testChapter(id = id, name = name, number = number)

    private fun SeriesFixture.opened(): ChapterRef? = (state.navRequest?.destination as? SeriesDestination.OpenChapter)?.chapter

    // The button

    @Test
    fun `with no history the reader starts at the lowest numbered chapter`() =
        runSeriesTest(chapters = chaptersOf(5).sortedByDescending { it.number }) {
            val resume = state.resume

            assertEquals("c1", resume?.chapterId)
            assertEquals("Chapter 1", resume?.chapterTitle)
            assertEquals(false, resume?.isContinue)
            assertEquals(
                listOf("c1"),
                state.chapters.rows
                    .filter { it.isResume }
                    .map { it.id },
            )
        }

    @Test
    fun `a saved chapter that is in the list is a continue at that chapter`() =
        runSeriesTest {
            readMarks.set(SERIES, readState(read = setOf("c1", "c2"), at = anchorAt("c3")))
            settle()

            val resume = state.resume
            assertEquals("c3", resume?.chapterId)
            assertEquals("Chapter 3", resume?.chapterTitle)
            assertEquals(true, resume?.isContinue)
            assertEquals(
                listOf("c3"),
                state.chapters.rows
                    .filter { it.isResume }
                    .map { it.id },
            )
        }

    @Test
    fun `a saved chapter nothing in the list matches is a continue that guesses the start`() =
        runSeriesTest {
            readMarks.set(SERIES, readState(at = anchorAt("gone")))
            settle()

            assertEquals("c1", state.resume?.chapterId)
            assertEquals(true, state.resume?.isContinue)
            assertEquals(0.0, state.resume?.progressFraction)
        }

    @Test
    fun `on a tie the first lowest numbered chapter in the source order starts`() =
        runSeriesTest(chapters = listOf(named("late", 4.0), named("first", 1.0), named("second", 1.0))) {
            assertEquals("first", state.resume?.chapterId)
        }

    @Test
    fun `a resume chapter the source left unnamed reads Chapter N by its place in reading order`() =
        runSeriesTest(chapters = listOf(named("b", 2.0, name = ""), named("a", 1.0, name = ""))) {
            readMarks.set(SERIES, readState(at = anchorAt("b")))
            settle()

            assertEquals("Chapter 2", state.resume?.chapterTitle)
        }

    @Test
    fun `a locked resume chapter reads its clean title`() =
        runSeriesTest(chapters = listOf(named("a", 1.0, name = "One (Locked, unlocks in 3h)"))) {
            assertEquals("One", state.resume?.chapterTitle)
        }

    @Test
    fun `the button follows the read marks while the page is open`() =
        runSeriesTest {
            assertEquals(false, state.resume?.isContinue)

            readMarks.set(SERIES, readState(at = anchorAt("c7")))
            settle()
            assertEquals("c7", state.resume?.chapterId)
            assertEquals(true, state.resume?.isContinue)

            readMarks.set(SERIES, readState(at = anchorAt("c8")))
            settle()
            assertEquals("c8", state.resume?.chapterId)
        }

    @Test
    fun `an empty chapter list has no button`() =
        runSeriesTest(chapters = emptyList()) {
            assertNull(state.resume)
            assertEquals(0, state.chapters.total)
            assertNull(state.chapters.error)
            assertFalse(state.chapters.isLoading)
        }

    @Test
    fun `a search that matches nothing leaves the button where it was`() =
        runSeriesTest {
            readMarks.set(SERIES, readState(at = anchorAt("c3")))
            settle()

            send(SeriesEvent.SearchChapters("zzz"))

            assertEquals("c3", state.resume?.chapterId)
        }

    // Opening a chapter

    @Test
    fun `resume asks to open the chapter the button points at`() =
        runSeriesTest {
            readMarks.set(SERIES, readState(at = anchorAt("c12")))
            settle()

            send(SeriesEvent.Resume)

            assertEquals(ChapterRef(SERIES, "c12"), opened())
        }

    @Test
    fun `resume with no history opens the first chapter`() =
        runSeriesTest {
            send(SeriesEvent.Resume)

            assertEquals(ChapterRef(SERIES, "c1"), opened())
        }

    @Test
    fun `resume with no chapters does nothing`() =
        runSeriesTest(chapters = emptyList()) {
            send(SeriesEvent.Resume)

            assertNull(state.navRequest)
        }

    @Test
    fun `a chapter of the list opens`() =
        runSeriesTest {
            send(SeriesEvent.OpenChapter("c9"))

            assertEquals(ChapterRef(SERIES, "c9"), opened())
        }

    @Test
    fun `a chapter the list does not hold does nothing`() =
        runSeriesTest {
            send(SeriesEvent.OpenChapter("nope"))

            assertNull(state.navRequest)
        }

    @Test
    fun `a chapter the filters hide still opens`() =
        runSeriesTest {
            send(SeriesEvent.SearchChapters("12"))

            send(SeriesEvent.OpenChapter("c3"))

            assertEquals(ChapterRef(SERIES, "c3"), opened())
        }

    @Test
    fun `the view clears a request by its id`() =
        runSeriesTest {
            send(SeriesEvent.OpenChapter("c9"))
            val request = assertNotNull(state.navRequest)

            send(SeriesEvent.NavHandled(request.id + 100))
            assertEquals(request, state.navRequest)

            send(SeriesEvent.NavHandled(request.id))
            assertNull(state.navRequest)
        }

    @Test
    fun `asking for the same chapter twice is two requests`() =
        runSeriesTest {
            send(SeriesEvent.OpenChapter("c9"))
            val first = assertNotNull(state.navRequest)
            send(SeriesEvent.NavHandled(first.id))

            send(SeriesEvent.OpenChapter("c9"))
            val second = assertNotNull(state.navRequest)

            assertNotEquals(first.id, second.id)
            assertTrue(second.id > first.id)
        }

    @Test
    fun `opening a chapter leaves the rest of the page as it was`() =
        runSeriesTest {
            val before = state

            send(SeriesEvent.OpenChapter("c9"))

            assertEquals(before.copy(navRequest = state.navRequest), state)
            assertEquals(before.chapters, state.chapters)
        }
}
