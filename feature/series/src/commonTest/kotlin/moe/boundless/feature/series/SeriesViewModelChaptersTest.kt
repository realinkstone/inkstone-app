package moe.boundless.feature.series

import kotlinx.coroutines.flow.first
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.preferences.ChapterListSettings
import moe.boundless.data.library.ReadState
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.feature.series.library.anchorAt
import moe.boundless.feature.series.library.readState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The chapter list, its order, its filters and the saved switches (design section 5.6). */
class SeriesViewModelChaptersTest {
    private fun named(
        id: String,
        number: Double,
        scanlator: String? = null,
        name: String = "Chapter ${number.toString().removeSuffix(".0")}",
    ): SourceChapter = testChapter(id = id, name = name, number = number, scanlator = scanlator)

    // Order

    @Test
    fun `chapters are newest first by default`() =
        runSeriesTest(chapters = chaptersOf(5)) {
            assertEquals(listOf("c5", "c4", "c3", "c2", "c1"), rowIds)
            assertEquals(ChapterSort.NewestFirst, state.filters.sort)
        }

    @Test
    fun `an oldest first reader sees the chapters going up`() =
        runSeriesTest(chapters = chaptersOf(5), settings = ChapterListSettings(newestFirst = false)) {
            assertEquals(listOf("c1", "c2", "c3", "c4", "c5"), rowIds)
            assertEquals(ChapterSort.OldestFirst, state.filters.sort)
        }

    @Test
    fun `the order goes by number and not by the order the source gave`() =
        runSeriesTest(
            chapters = listOf(named("c3", 3.0), named("c1", 1.0), named("c2", 2.0)),
            settings = ChapterListSettings(newestFirst = false),
        ) {
            assertEquals(listOf("c1", "c2", "c3"), rowIds)
        }

    @Test
    fun `choosing a sort saves it for every title and the page follows`() =
        runSeriesTest(chapters = chaptersOf(3)) {
            send(SeriesEvent.SetSort(ChapterSort.OldestFirst))

            assertEquals(false, preferencesNow().newestFirst)
            assertEquals(listOf("c1", "c2", "c3"), rowIds)
            assertEquals(ChapterSort.OldestFirst, state.filters.sort)

            send(SeriesEvent.SetSort(ChapterSort.NewestFirst))

            assertEquals(true, preferencesNow().newestFirst)
            assertEquals(listOf("c3", "c2", "c1"), rowIds)
        }

    @Test
    fun `a saved switch changed elsewhere applies to the open page`() =
        runSeriesTest(chapters = chaptersOf(3)) {
            preferences.setNewestFirst(false)
            preferences.setHideRead(true)
            preferences.setMergeDuplicates(true)
            settle()

            assertEquals(listOf("c1", "c2", "c3"), rowIds)
            assertEquals(true, state.filters.hideRead)
            assertEquals(true, state.filters.mergeDuplicates)
            assertEquals(1, fake.chaptersCalls.size)
        }

    @Test
    fun `a saved switch is applied to the first list the page shows`() {
        val seen = mutableListOf<List<String>>()
        runSeriesTest(
            chapters = chaptersOf(5),
            settings = ChapterListSettings(hideRead = true, newestFirst = false),
            settle = false,
        ) {
            readMarks.set(SERIES, readState(read = setOf("c1", "c2"), at = anchorAt("c4")))
            val states = recordStates()
            settle()

            states.filter { it.chapters.rows.isNotEmpty() }.forEach { seen += it.chapters.rows.map { row -> row.id } }
            assertEquals(listOf(listOf("c3", "c4", "c5")), seen.distinct())
        }
    }

    @Test
    fun `a novel keeps the order the source gave and cannot be sorted`() =
        runSeriesTest(
            sources = listOf(testInstalled(id = SOURCE_ID, medium = SourceMedium.Novel)),
            chapters = listOf(named("c3", 3.0), named("c1", 1.0), named("c2", 2.0)),
        ) {
            assertEquals(listOf("c3", "c1", "c2"), rowIds)
            assertFalse(state.chapters.canSort)

            send(SeriesEvent.SetSort(ChapterSort.OldestFirst))

            assertEquals(true, preferencesNow().newestFirst)
            assertEquals(listOf("c3", "c1", "c2"), rowIds)
        }

    @Test
    fun `a title of a source that declares both is a novel by the medium of its details`() =
        runSeriesTest(
            sources = listOf(testInstalled(id = SOURCE_ID, medium = SourceMedium.Both)),
            details = testManga(mangaId = MANGA_ID, medium = SourceMedium.Novel),
            chapters = listOf(named("c3", 3.0), named("c1", 1.0), named("c2", 2.0)),
        ) {
            assertEquals(SourceMedium.Novel, state.header?.medium)
            assertEquals(listOf("c3", "c1", "c2"), rowIds)
            assertFalse(state.chapters.canSort)
        }

    @Test
    fun `a title of a source that declares both is a comic by the medium of its details`() =
        runSeriesTest(
            sources = listOf(testInstalled(id = SOURCE_ID, medium = SourceMedium.Both)),
            details = testManga(mangaId = MANGA_ID, medium = SourceMedium.Comics),
            chapters = listOf(named("c3", 3.0), named("c1", 1.0), named("c2", 2.0)),
        ) {
            assertEquals(listOf("c3", "c2", "c1"), rowIds)
            assertTrue(state.chapters.canSort)
        }

    @Test
    fun `the medium of the details wins over the one of a novel source`() =
        runSeriesTest(
            sources = listOf(testInstalled(id = SOURCE_ID, medium = SourceMedium.Novel)),
            details = testManga(mangaId = MANGA_ID, medium = SourceMedium.Comics),
            chapters = listOf(named("c3", 3.0), named("c1", 1.0), named("c2", 2.0)),
        ) {
            assertEquals(listOf("c3", "c2", "c1"), rowIds)
        }

    // Hide read

    @Test
    fun `hide read drops the chapters read before the resume chapter and Continue still resumes`() =
        runSeriesTest(settings = ChapterListSettings(newestFirst = false)) {
            readMarks.set(SERIES, readState(read = (1..11).map { "c$it" }.toSet(), at = anchorAt("c12")))
            settle()
            assertEquals(30, state.chapters.rows.size)

            send(SeriesEvent.SetHideRead(true))

            assertEquals(true, preferencesNow().hideRead)
            assertEquals(true, state.filters.hideRead)
            assertEquals(19, state.chapters.rows.size)
            assertEquals(30, state.chapters.total)
            assertEquals("c12", rowIds.first())
            assertEquals("c12", state.resume?.chapterId)
            assertEquals(true, state.resume?.isContinue)

            send(SeriesEvent.SetHideRead(false))
            assertEquals(30, state.chapters.rows.size)
        }

    @Test
    fun `hide read with no history drops nothing`() =
        runSeriesTest(settings = ChapterListSettings(hideRead = true)) {
            assertEquals(30, state.chapters.rows.size)
            assertEquals(false, state.resume?.isContinue)
        }

    @Test
    fun `hide read with read chapters but no resume chapter drops nothing`() =
        runSeriesTest(settings = ChapterListSettings(hideRead = true)) {
            readMarks.set(SERIES, readState(read = setOf("c1", "c2", "c3")))
            settle()

            assertEquals(30, state.chapters.rows.size)
            assertEquals("c1", state.resume?.chapterId)
        }

    @Test
    fun `hide read keeps a chapter read after the resume chapter`() =
        runSeriesTest(settings = ChapterListSettings(hideRead = true, newestFirst = false)) {
            readMarks.set(SERIES, readState(read = setOf("c1", "c2", "c20"), at = anchorAt("c5")))
            settle()

            assertEquals(28, state.chapters.rows.size)
            assertTrue(
                state.chapters.rows
                    .first { it.id == "c20" }
                    .isRead,
            )
            assertFalse("c1" in rowIds)
        }

    // Merge duplicates

    @Test
    fun `merge keeps the later copy of a repeated number and says it removed something`() =
        runSeriesTest(
            chapters = listOf(named("a1", 1.0), named("a2", 2.0, "Alpha"), named("b2", 2.0, "Beta"), named("a3", 3.0)),
            settings = ChapterListSettings(newestFirst = false),
        ) {
            assertTrue(state.chapters.hasDuplicates)
            assertEquals(4, state.chapters.rows.size)

            send(SeriesEvent.SetMergeDuplicates(true))

            assertEquals(true, preferencesNow().mergeDuplicates)
            assertEquals(listOf("a1", "b2", "a3"), rowIds)
            assertEquals(4, state.chapters.total)
        }

    @Test
    fun `a list with nothing to merge says so`() =
        runSeriesTest {
            assertFalse(state.chapters.hasDuplicates)
        }

    // Search and group

    @Test
    fun `a search narrows the list and the rows are the filtered count`() =
        runSeriesTest {
            send(SeriesEvent.SearchChapters("12"))

            assertEquals(listOf("c12"), rowIds)
            assertEquals(30, state.chapters.total)
            assertEquals("12", state.filters.query)

            send(SeriesEvent.SearchChapters(""))
            assertEquals(30, state.chapters.rows.size)
        }

    @Test
    fun `a search with no match leaves an empty list and the count`() =
        runSeriesTest {
            send(SeriesEvent.SearchChapters("zzz"))

            assertTrue(state.chapters.rows.isEmpty())
            assertEquals(30, state.chapters.total)
            assertNull(state.chapters.error)
            assertTrue(state.filters.isNarrowing)
            assertEquals("c1", state.resume?.chapterId)
        }

    @Test
    fun `the same search again publishes nothing new`() =
        runSeriesTest {
            send(SeriesEvent.SearchChapters("12"))
            val before = state

            send(SeriesEvent.SearchChapters("12"))

            assertSame(before, state)
        }

    @Test
    fun `groups list by chapter count and choosing one narrows the list`() =
        runSeriesTest(
            chapters = listOf(named("a", 1.0, "Alpha"), named("b", 2.0, "Beta"), named("c", 3.0, "Beta")),
            settings = ChapterListSettings(newestFirst = false),
        ) {
            assertEquals(listOf("Beta", "Alpha"), state.chapters.scanlators)

            send(SeriesEvent.SelectScanlator("Alpha"))

            assertEquals(listOf("a"), rowIds)
            assertEquals(3, state.chapters.total)
            assertEquals("Alpha", state.filters.scanlator)

            send(SeriesEvent.SelectScanlator(null))
            assertEquals(3, state.chapters.rows.size)
            assertNull(state.filters.scanlator)
        }

    @Test
    fun `a page with a single group lists one group`() =
        runSeriesTest(chapters = listOf(named("a", 1.0, "Alpha"), named("b", 2.0, "Alpha"))) {
            assertEquals(listOf("Alpha"), state.chapters.scanlators)
        }

    @Test
    fun `clear filters empties the search and the group and leaves the saved switches`() =
        runSeriesTest(
            chapters = listOf(named("a", 1.0, "Alpha"), named("b", 2.0, "Beta")),
            settings = ChapterListSettings(hideRead = true, mergeDuplicates = true, newestFirst = false),
        ) {
            send(SeriesEvent.SearchChapters("zzz"))
            send(SeriesEvent.SelectScanlator("Beta"))
            assertTrue(state.chapters.rows.isEmpty())

            send(SeriesEvent.ClearChapterFilters)

            assertEquals("", state.filters.query)
            assertNull(state.filters.scanlator)
            assertEquals(true, state.filters.hideRead)
            assertEquals(true, state.filters.mergeDuplicates)
            assertEquals(listOf("a", "b"), rowIds)
            assertEquals(true, preferencesNow().hideRead)
            assertEquals(true, preferencesNow().mergeDuplicates)
        }

    @Test
    fun `clear filters with nothing to clear changes nothing`() =
        runSeriesTest {
            val before = state

            send(SeriesEvent.ClearChapterFilters)

            assertSame(before, state)
        }

    @Test
    fun `the search and the group are kept when the list is refreshed`() =
        runSeriesTest {
            send(SeriesEvent.SearchChapters("12"))

            send(SeriesEvent.Refresh)

            assertEquals("12", state.filters.query)
            assertEquals(listOf("c12"), rowIds)
        }

    @Test
    fun `the filters combine`() =
        runSeriesTest(
            chapters =
                listOf(
                    named("a1", 1.0, "Odd"),
                    named("a2", 2.0, "Even"),
                    named("b2", 2.0, "Even"),
                    named("a3", 3.0, "Odd"),
                    named("a4", 4.0, "Even"),
                ),
            settings = ChapterListSettings(hideRead = true, mergeDuplicates = true, newestFirst = false),
        ) {
            readMarks.set(SERIES, readState(read = setOf("a1"), at = anchorAt("a3")))
            settle()
            send(SeriesEvent.SelectScanlator("Even"))
            send(SeriesEvent.SearchChapters("chapter"))

            assertEquals(listOf("b2", "a4"), rowIds)
        }

    // Rows

    @Test
    fun `a row carries what the chapter says and the read mark`() =
        runSeriesTest(
            chapters =
                listOf(
                    SourceChapter("c1", "The Start", 1.0, 1_000L, "Alpha", "2"),
                    SourceChapter("c2", "Half", 1.5, null, null, null),
                ),
            settings = ChapterListSettings(newestFirst = false),
        ) {
            readMarks.set(SERIES, readState(read = setOf("c2")))
            settle()

            val first = state.chapters.rows[0]
            assertEquals(
                ChapterRow("c1", "The Start", "1", 1_000L, "Alpha", "2", isRead = false, lockedCountdown = null, isResume = true),
                first,
            )
            val second = state.chapters.rows[1]
            assertEquals("1.5", second.numberText)
            assertTrue(second.isRead)
            assertFalse(second.isResume)
        }

    @Test
    fun `a locked chapter shows its clean title and the countdown the source wrote`() =
        runSeriesTest(chapters = listOf(named("c1", 1.0, name = "Chapter 1 (Locked, unlocks in 5h 3m)"))) {
            val row = state.chapters.rows.single()
            assertEquals("Chapter 1", row.title)
            assertEquals("5h 3m", row.lockedCountdown)
        }

    @Test
    fun `an unnamed chapter reads Chapter N by its place in reading order`() =
        runSeriesTest(
            chapters = listOf(named("b", 6.0, name = ""), named("a", 5.0, name = "Five"), named("z", 4.0, name = "")),
            settings = ChapterListSettings(newestFirst = true),
        ) {
            assertEquals(listOf("Chapter 3", "Five", "Chapter 1"), state.chapters.rows.map { it.title })
        }

    @Test
    fun `read marks changing while the page is open update the rows`() =
        runSeriesTest(chapters = chaptersOf(3), settings = ChapterListSettings(newestFirst = false)) {
            assertEquals(listOf(false, false, false), state.chapters.rows.map { it.isRead })

            readMarks.set(SERIES, readState(read = setOf("c1", "c2"), at = anchorAt("c3")))
            settle()

            assertEquals(listOf(true, true, false), state.chapters.rows.map { it.isRead })
            assertEquals("c3", state.resume?.chapterId)
            assertEquals(1, fake.chaptersCalls.size)
        }

    @Test
    fun `a list that did not change is handed out again`() =
        runSeriesTest {
            val before = state.chapters

            send(SeriesEvent.ToggleSynopsis)
            readMarks.set(SERIES, ReadState.None)
            settle()

            assertSame(before, state.chapters)
        }

    @Test
    fun `a chapter list of ten thousand builds in one state`() =
        runSeriesTest(chapters = chaptersOf(10_000)) {
            assertEquals(10_000, state.chapters.total)
            assertEquals(10_000, state.chapters.rows.size)
            assertEquals("c10000", rowIds.first())
        }

    // A source that repeats a chapter id

    private val repeated =
        listOf(
            named("c1", 1.0, name = "First one"),
            named("c2", 2.0),
            named("c1", 3.0, name = "Second one"),
            named("c3", 4.0),
        )

    @Test
    fun `a source that repeats a chapter id lists it once and the first wins`() =
        runSeriesTest(chapters = repeated, settings = ChapterListSettings(newestFirst = false)) {
            assertEquals(listOf("c1", "c2", "c3"), rowIds)
            assertEquals(
                "First one",
                state.chapters.rows
                    .first()
                    .title,
            )
            assertEquals(rowIds.distinct(), rowIds)
        }

    @Test
    fun `the total counts the kept chapters`() =
        runSeriesTest(chapters = repeated) {
            assertEquals(3, state.chapters.total)
        }

    @Test
    fun `read marks and dates match a repeated id by id`() {
        runSeriesTest(
            chapters = repeated,
            settings = ChapterListSettings(newestFirst = false),
            prepare = { dateBatches.add(Outcome.Success(ChapterDates(mapOf("c1" to 77L), done = true))) },
            settle = false,
        ) {
            readMarks.set(SERIES, readState(read = setOf("c1"), at = anchorAt("c1")))
            settle()

            val first = state.chapters.rows.first()
            assertEquals("c1", first.id)
            assertTrue(first.isRead)
            assertTrue(first.isResume)
            assertEquals(77L, first.timeEpochMillis)
            assertEquals(1, state.chapters.rows.count { it.isRead })
        }
    }

    @Test
    fun `a repeated id in a refreshed list is listed once as well`() {
        var chapters = chaptersOf(2)
        runSeriesTest(prepare = { chaptersHandler = { Outcome.Success(chapters) } }) {
            chapters = repeated

            send(SeriesEvent.Refresh)

            assertEquals(3, state.chapters.total)
            assertEquals(rowIds.distinct(), rowIds)
        }
    }

    private suspend fun SeriesFixture.preferencesNow(): ChapterListSettings = preferences.settings.first()
}
