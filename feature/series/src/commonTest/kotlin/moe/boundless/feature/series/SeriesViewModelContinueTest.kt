package moe.boundless.feature.series

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.preferences.ChapterListSettings
import moe.boundless.data.testing.FakeReadingHistory
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testHistoryRecord
import moe.boundless.feature.series.library.anchorAt
import moe.boundless.feature.series.library.readState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The Continue button resolved against the live list, the cases of the Dart `_resumeTarget` (design sections 5.4 and 9). */
class SeriesViewModelContinueTest {
    private val oldestFirst = ChapterListSettings(newestFirst = false)

    private fun SeriesFixture.opened(): ChapterRef? = (state.navRequest?.destination as? SeriesDestination.OpenChapter)?.chapter

    private fun named(
        id: String,
        number: Double,
        name: String = "Chapter ${number.toString().removeSuffix(".0")}",
    ): SourceChapter = testChapter(id = id, name = name, number = number)

    @Test
    fun `a saved chapter found by id continues at its saved position`() =
        runSeriesTest {
            readMarks.set(SERIES, readState(at = anchorAt("c3", number = 3.0, progress = 0.4)))
            settle()

            assertEquals("c3", state.resume?.chapterId)
            assertEquals(0.4, state.resume?.progressFraction)
            assertEquals(true, state.resume?.isContinue)

            send(SeriesEvent.Resume)
            assertEquals(ChapterRef(SERIES, "c3"), opened())
        }

    @Test
    fun `a renumbered source continues at the chapter with the same number`() =
        runSeriesTest(chapters = (1..5).map { named("new$it", it.toDouble()) }) {
            readMarks.set(SERIES, readState(at = anchorAt("c3", number = 3.0, progress = 0.4)))
            settle()

            assertEquals("new3", state.resume?.chapterId)
            assertEquals(0.4, state.resume?.progressFraction)
            assertEquals(true, state.resume?.isContinue)
            assertNull(state.chapterChoices)

            send(SeriesEvent.Resume)
            assertEquals(ChapterRef(SERIES, "new3"), opened())
        }

    @Test
    fun `a chapter found by its label opens from the top`() =
        runSeriesTest(chapters = listOf(named("p", 0.0, "Prologue"), named("q", 1.0))) {
            readMarks.set(SERIES, readState(at = anchorAt("gone", label = "prologue", progress = 0.8)))
            settle()

            assertEquals("p", state.resume?.chapterId)
            assertEquals(0.0, state.resume?.progressFraction)
            assertEquals(true, state.resume?.isContinue)

            send(SeriesEvent.Resume)
            assertEquals(ChapterRef(SERIES, "p"), opened())
            assertNull(state.chapterChoices)
        }

    @Test
    fun `a finished chapter continues at the next one from the top`() =
        runSeriesTest(chapters = chaptersOf(5)) {
            readMarks.set(SERIES, readState(at = anchorAt("c3", number = 3.0, progress = 1.0)))
            settle()

            assertEquals("c4", state.resume?.chapterId)
            assertEquals(0.0, state.resume?.progressFraction)
            assertEquals(true, state.resume?.isContinue)

            send(SeriesEvent.Resume)
            assertEquals(ChapterRef(SERIES, "c4"), opened())
        }

    @Test
    fun `a chapter marked read with no recorded progress also moves on`() =
        runSeriesTest(chapters = chaptersOf(5)) {
            readMarks.set(SERIES, readState(read = setOf("c3"), at = anchorAt("c3", number = 3.0, progress = 0.0)))
            settle()

            assertEquals("c4", state.resume?.chapterId)
        }

    @Test
    fun `a read chapter left halfway continues halfway`() =
        runSeriesTest(chapters = chaptersOf(5)) {
            readMarks.set(SERIES, readState(read = setOf("c3"), at = anchorAt("c3", number = 3.0, progress = 0.5)))
            settle()

            assertEquals("c3", state.resume?.chapterId)
            assertEquals(0.5, state.resume?.progressFraction)
        }

    @Test
    fun `the last chapter finished stays on it`() =
        runSeriesTest(chapters = chaptersOf(5)) {
            readMarks.set(SERIES, readState(read = setOf("c5"), at = anchorAt("c5", number = 5.0, progress = 1.0)))
            settle()

            assertEquals("c5", state.resume?.chapterId)
            assertEquals(true, state.resume?.isContinue)

            send(SeriesEvent.Resume)
            assertEquals(ChapterRef(SERIES, "c5"), opened())
        }

    @Test
    fun `a newest first source advances by number and not by position`() =
        runSeriesTest(chapters = chaptersOf(5).reversed()) {
            readMarks.set(SERIES, readState(at = anchorAt("c3", number = 3.0, progress = 1.0)))
            settle()

            assertEquals("c4", state.resume?.chapterId)
        }

    @Test
    fun `with no history the button starts at the lowest numbered chapter`() =
        runSeriesTest(chapters = chaptersOf(5).reversed()) {
            assertEquals("c1", state.resume?.chapterId)
            assertEquals(false, state.resume?.isContinue)
            assertEquals(0.0, state.resume?.progressFraction)

            send(SeriesEvent.Resume)
            assertEquals(ChapterRef(SERIES, "c1"), opened())
        }

    @Test
    fun `the button continues at the furthest chapter the history holds`() =
        runSeriesTest(chapters = chaptersOf(8)) {
            val history = FakeReadingHistory()
            history.seed(
                testHistoryRecord(mangaId = MANGA_ID, sourceId = SOURCE_ID, chapterId = "c2", number = 2.0, progress = 0.3, at = 2_000L),
                testHistoryRecord(mangaId = MANGA_ID, sourceId = SOURCE_ID, chapterId = "c6", number = 6.0, progress = 0.6, at = 1_000L),
            )
            readMarks.set(SERIES, readState(at = history.anchorFor(SERIES)))
            settle()

            assertEquals("c6", state.resume?.chapterId)
            assertEquals(0.6, state.resume?.progressFraction)
            assertEquals(true, state.resume?.isContinue)
        }

    // The filters follow the resolved chapter

    @Test
    fun `hide read keeps the chapter the button resolved to`() =
        runSeriesTest(settings = ChapterListSettings(hideRead = true, newestFirst = false)) {
            readMarks.set(SERIES, readState(read = (1..12).map { "c$it" }.toSet(), at = anchorAt("c12", number = 12.0, progress = 1.0)))
            settle()

            assertEquals("c13", state.resume?.chapterId)
            assertEquals("c13", rowIds.first())
            assertEquals(18, rowIds.size)
            assertEquals(
                listOf("c13"),
                state.chapters.rows
                    .filter { it.isResume }
                    .map { it.id },
            )
        }

    @Test
    fun `hide read follows a chapter found by number after a renumber`() =
        runSeriesTest(
            chapters = (1..10).map { named("new$it", it.toDouble()) },
            settings = ChapterListSettings(hideRead = true, newestFirst = false),
        ) {
            readMarks.set(SERIES, readState(read = (1..4).map { "new$it" }.toSet(), at = anchorAt("c5", number = 5.0, progress = 0.5)))
            settle()

            assertEquals("new5", rowIds.first())
            assertEquals(6, rowIds.size)
        }

    @Test
    fun `hide read starts from the guess when the saved chapter cannot be found`() =
        runSeriesTest(settings = ChapterListSettings(hideRead = true, newestFirst = false)) {
            readMarks.set(SERIES, readState(read = setOf("c1", "c2"), at = anchorAt("gone")))
            settle()

            assertEquals(30, rowIds.size)
            assertEquals("c1", state.resume?.chapterId)
        }

    @Test
    fun `merge duplicates keeps the copy the button resolved to`() =
        runSeriesTest(
            chapters = listOf(named("a1", 1.0), named("a2", 2.0, "Two Alpha"), named("b2", 2.0, "Two Beta"), named("a3", 3.0)),
            settings = ChapterListSettings(mergeDuplicates = true, newestFirst = false),
        ) {
            readMarks.set(SERIES, readState(at = anchorAt("gone", number = 2.0, label = "Two Alpha")))
            settle()

            assertEquals("a2", state.resume?.chapterId)
            assertEquals(listOf("a1", "a2", "a3"), rowIds)
        }

    @Test
    fun `merge duplicates keeps the last copy when the label does not decide`() =
        runSeriesTest(
            chapters = listOf(named("a1", 1.0), named("a2", 2.0, "Two Alpha"), named("b2", 2.0, "Two Beta"), named("a3", 3.0)),
            settings = ChapterListSettings(mergeDuplicates = true, newestFirst = false),
        ) {
            readMarks.set(SERIES, readState(at = anchorAt("gone", number = 2.0, label = "Chapter ?")))
            settle()

            assertEquals("b2", state.resume?.chapterId)
            assertEquals(listOf("a1", "b2", "a3"), rowIds)
        }

    // Following the history

    @Test
    fun `the button follows a new furthest chapter while the page is open`() =
        runSeriesTest(chapters = chaptersOf(10)) {
            readMarks.set(SERIES, readState(at = anchorAt("c2", number = 2.0)))
            settle()
            assertEquals("c2", state.resume?.chapterId)

            readMarks.set(SERIES, readState(read = setOf("c2"), at = anchorAt("c2", number = 2.0, progress = 1.0)))
            settle()

            assertEquals("c3", state.resume?.chapterId)
            assertEquals(1, fake.chaptersCalls.size)
        }
}
