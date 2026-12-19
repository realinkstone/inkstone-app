package moe.boundless.feature.series.library

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.series.SERIES
import moe.boundless.feature.series.SOURCE_ID
import moe.boundless.feature.series.SeriesDestination
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesFixture
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.runSeriesTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The question "Which chapter?" for a Continue that cannot be pinned to one chapter (design sections 5.4 and 9). */
class ChapterQuestionTest {
    private val extras =
        listOf(
            testChapter(id = "a", name = "Extra", number = 0.0),
            testChapter(id = "b", name = "Extra", number = 0.0),
            testChapter(id = "c1", name = "Chapter 1", number = 1.0),
            testChapter(id = "c2", name = "Chapter 2", number = 2.0),
        )

    private val sparse =
        listOf(
            testChapter(id = "s10", name = "Chapter 10", number = 10.0),
            testChapter(id = "s20", name = "Chapter 20", number = 20.0),
            testChapter(id = "s30", name = "Chapter 30", number = 30.0),
        )

    private val unnamed: List<SourceChapter> =
        listOf(testChapter(id = "x", name = "", number = 2.0), testChapter(id = "y", name = "", number = 1.0))

    private fun SeriesFixture.opened(): ChapterRef? = (state.navRequest?.destination as? SeriesDestination.OpenChapter)?.chapter

    private suspend fun SeriesFixture.savedLabel(
        label: String,
        number: Double? = null,
    ) {
        readMarks.set(SERIES, readState(at = anchorAt("gone", number = number, label = label)))
        settle()
    }

    // Asking

    @Test
    fun `a label several chapters share asks which of them`() =
        runSeriesTest(chapters = extras) {
            savedLabel("Extra")

            send(SeriesEvent.Resume)

            val question = assertNotNull(state.chapterChoices)
            assertEquals("A Series", question.seriesTitle)
            assertEquals("Extra", question.savedLabel)
            assertTrue(question.ambiguous)
            assertEquals(listOf("a", "b"), question.choices.map { it.chapterId })
            assertEquals(listOf("Extra", "Extra"), question.choices.map { it.title })
            assertNull(question.highlightChapterId)
            assertNull(state.navRequest)
        }

    @Test
    fun `a chapter the source no longer lists asks with the whole list and the closest highlighted`() =
        runSeriesTest(chapters = sparse) {
            savedLabel("Chapter 18", number = 18.0)

            send(SeriesEvent.Resume)

            val question = assertNotNull(state.chapterChoices)
            assertFalse(question.ambiguous)
            assertEquals("Chapter 18", question.savedLabel)
            assertEquals(listOf("s10", "s20", "s30"), question.choices.map { it.chapterId })
            assertEquals("s20", question.highlightChapterId)
            assertNull(state.navRequest)
        }

    @Test
    fun `the button of an undecided continue points at the closest guess`() =
        runSeriesTest(chapters = sparse) {
            savedLabel("Chapter 18", number = 18.0)

            assertEquals("s20", state.resume?.chapterId)
            assertEquals(true, state.resume?.isContinue)
            assertEquals(
                listOf("s20"),
                state.chapters.rows
                    .filter { it.isResume }
                    .map { it.id },
            )
        }

    @Test
    fun `nothing asks until the reader taps Continue`() =
        runSeriesTest(chapters = extras) {
            savedLabel("Extra")

            assertNull(state.chapterChoices)
        }

    @Test
    fun `a continue that is decided does not ask`() =
        runSeriesTest(chapters = sparse) {
            readMarks.set(SERIES, readState(at = anchorAt("s20", number = 20.0)))
            settle()

            send(SeriesEvent.Resume)

            assertNull(state.chapterChoices)
            assertEquals(ChapterRef(SERIES, "s20"), opened())
        }

    @Test
    fun `opening a chapter from the list never asks`() =
        runSeriesTest(chapters = extras) {
            savedLabel("Extra")

            send(SeriesEvent.OpenChapter("c2"))

            assertNull(state.chapterChoices)
            assertEquals(ChapterRef(SERIES, "c2"), opened())
        }

    // Answering

    @Test
    fun `choosing a chapter opens it and closes the question`() =
        runSeriesTest(chapters = extras) {
            savedLabel("Extra")
            send(SeriesEvent.Resume)

            send(SeriesEvent.ChooseChapter("b"))

            assertEquals(ChapterRef(SERIES, "b"), opened())
            assertNull(state.chapterChoices)
        }

    @Test
    fun `a chapter of the whole list question can be chosen`() =
        runSeriesTest(chapters = sparse) {
            savedLabel("Chapter 18", number = 18.0)
            send(SeriesEvent.Resume)

            send(SeriesEvent.ChooseChapter("s30"))

            assertEquals(ChapterRef(SERIES, "s30"), opened())
            assertNull(state.chapterChoices)
        }

    @Test
    fun `a chapter that is not among the choices does nothing`() =
        runSeriesTest(chapters = extras) {
            savedLabel("Extra")
            send(SeriesEvent.Resume)
            val asked = state

            send(SeriesEvent.ChooseChapter("c1"))
            send(SeriesEvent.ChooseChapter("nope"))

            assertSame(asked, state)
        }

    @Test
    fun `choosing with no question open does nothing`() =
        runSeriesTest {
            val before = state

            send(SeriesEvent.ChooseChapter("c3"))

            assertSame(before, state)
            assertNull(state.navRequest)
        }

    @Test
    fun `dismissing closes the question without opening anything`() =
        runSeriesTest(chapters = extras) {
            savedLabel("Extra")
            send(SeriesEvent.Resume)

            send(SeriesEvent.DismissChapterChoices)

            assertNull(state.chapterChoices)
            assertNull(state.navRequest)
        }

    @Test
    fun `dismissing with no question open changes nothing`() =
        runSeriesTest {
            val before = state

            send(SeriesEvent.DismissChapterChoices)

            assertSame(before, state)
        }

    @Test
    fun `the question can be asked again after it was dismissed`() =
        runSeriesTest(chapters = extras) {
            savedLabel("Extra")
            send(SeriesEvent.Resume)
            send(SeriesEvent.DismissChapterChoices)

            send(SeriesEvent.Resume)

            assertNotNull(state.chapterChoices)
        }

    @Test
    fun `the view clears the request of a chosen chapter like any other`() =
        runSeriesTest(chapters = extras) {
            savedLabel("Extra")
            send(SeriesEvent.Resume)
            send(SeriesEvent.ChooseChapter("a"))
            val request = assertNotNull(state.navRequest)

            send(SeriesEvent.NavHandled(request.id))

            assertNull(state.navRequest)
        }

    // Naming and going away

    @Test
    fun `an unnamed chapter in the question reads Chapter N by its place in reading order`() =
        runSeriesTest(chapters = unnamed) {
            savedLabel("Gone")

            send(SeriesEvent.Resume)

            val titles = assertNotNull(state.chapterChoices).choices.associate { it.chapterId to it.title }
            assertEquals("Chapter 2", titles.getValue("x"))
            assertEquals("Chapter 1", titles.getValue("y"))
        }

    @Test
    fun `the question goes away when the source does`() =
        runSeriesTest(chapters = extras) {
            savedLabel("Extra")
            send(SeriesEvent.Resume)
            assertNotNull(state.chapterChoices)

            installed.remove(SOURCE_ID)
            settle()

            assertEquals(SeriesPhase.SourceUnavailable, state.phase)
            assertNull(state.chapterChoices)
        }

    @Test
    fun `a page reloaded after its source came back has no question`() =
        runSeriesTest(chapters = extras) {
            savedLabel("Extra")
            send(SeriesEvent.Resume)
            installed.remove(SOURCE_ID)
            settle()

            installed.add(testInstalled(id = SOURCE_ID))
            settle()

            assertEquals(SeriesPhase.Ready, state.phase)
            assertNull(state.chapterChoices)
        }
}
