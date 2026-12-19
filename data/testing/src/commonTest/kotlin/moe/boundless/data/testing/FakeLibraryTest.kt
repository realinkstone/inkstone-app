@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.data.testing

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.data.library.ReadOrigin
import moe.boundless.data.library.RecordResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The in memory library, history and marks the state holder tests stand on behave as the database will. */
class FakeLibraryTest {
    private val library = FakeLibrary()

    private fun <T> Outcome<T>.value(): T = assertIs<Outcome.Success<T>>(this).value

    private fun ids(rows: List<moe.boundless.core.model.library.LibraryRow>) = rows.map { it.series.mangaId }

    @Test
    fun `adding a title twice keeps the first and says it is saved`() =
        runTest {
            library.add(testNewEntry("a", title = "First"))
            library.add(testNewEntry("a", title = "Second"))

            assertEquals("First", library.get(SeriesRef("ext", "a"))?.title)
            assertEquals(true, library.observeSaved(SeriesRef("ext", "a")).first())
            assertEquals(1, library.observeCount().first())
        }

    @Test
    fun `a page orders by the query and puts pinned titles first on the first page only`() =
        runTest {
            library.seed(testNewEntry("a", title = "Alpha"))
            library.seed(testNewEntry("b", title = "Beta"), pinned = true)
            library.seed(testNewEntry("c", title = "Gamma"))
            library.seed(testNewEntry("d", title = "Delta"))

            val first = library.page(LibraryQuery(), after = null, limit = 2).value()
            val second = library.page(LibraryQuery(), after = first.next, limit = 2).value()

            assertEquals(listOf("b", "a", "d"), ids(first.rows))
            assertEquals(listOf("c"), ids(second.rows))
            assertNull(second.next)
        }

    @Test
    fun `the visibility rule drops rows before they are paged`() =
        runTest {
            library.seed(testNewEntry("a", title = "Alpha"))
            library.seed(testNewEntry("b", title = "Beta"))

            val page = library.page(LibraryQuery(), null, 10, LibraryVisibility { it.series.mangaId != "a" }).value()

            assertEquals(listOf("b"), ids(page.rows))
        }

    @Test
    fun `a shelf scope shows only its titles and uncategorized shows the rest`() =
        runTest {
            library.seed(testNewEntry("a"))
            library.seed(testNewEntry("b"))
            val shelf = library.create("Action").value()
            library.assign(listOf(SeriesRef("ext", "a")), add = setOf(shelf.id), remove = emptySet())

            val onShelf = library.page(LibraryQuery(scope = LibraryScope.Shelf(shelf.id)), null, 10).value()
            val off = library.page(LibraryQuery(scope = LibraryScope.Uncategorized), null, 10).value()

            assertEquals(listOf("a"), ids(onShelf.rows))
            assertEquals(listOf("b"), ids(off.rows))
        }

    @Test
    fun `the chips and the search narrow a page`() =
        runTest {
            library.seed(testNewEntry("a", title = "Solo", known = 10))
            library.seed(testNewEntry("b", title = "Tower", known = 10))
            library.setReadStats(SeriesRef("ext", "a"), readCount = 3)

            val started = library.page(LibraryQuery(progress = LibraryProgressFilter.Started), null, 10).value()
            val searched = library.page(LibraryQuery(search = "tow"), null, 10).value()

            assertEquals(listOf("a"), ids(started.rows))
            assertEquals(listOf("b"), ids(searched.rows))
        }

    @Test
    fun `the downloaded chip reads the facts of the downloads slice`() =
        runTest {
            val marks = FakeTitleMarks()
            val fake = FakeLibrary(titleMarks = marks)
            fake.seed(testNewEntry("a"))
            fake.seed(testNewEntry("b"))
            marks.download(SeriesRef("ext", "b"))

            val page = fake.page(LibraryQuery(progress = LibraryProgressFilter.Downloaded), null, 10).value()

            assertEquals(listOf("b"), ids(page.rows))
        }

    @Test
    fun `removing titles takes their shelves and says how many were removed`() =
        runTest {
            library.seed(testNewEntry("a"))
            val shelf = library.create("Action").value()
            library.assign(listOf(SeriesRef("ext", "a")), setOf(shelf.id), emptySet())

            val removed = library.remove(listOf(SeriesRef("ext", "a"), SeriesRef("ext", "never-saved"))).value()

            assertEquals(1, removed)
            assertEquals(0, library.observeCount().first())
            assertNull(library.get(SeriesRef("ext", "a")))
            assertEquals(listOf(0), library.summaries.first().map { it.titleCount })
        }

    @Test
    fun `an observation applies the quiet baseline first and then reports arrivals`() =
        runTest {
            library.seed(testNewEntry("a", title = "Solo"))
            val series = SeriesRef("ext", "a")

            val baseline = library.applyObservations(listOf(ChapterObservation(series, 40, null, null)), 100L).value()
            val news = library.applyObservations(listOf(ChapterObservation(series, 43, 900L, null)), 200L).value()

            assertTrue(baseline.arrivals.isEmpty())
            assertEquals(3, news.arrivals.single().delta)
            assertEquals(3, library.get(series)?.newChapterCount)
            assertEquals(900L, library.get(series)?.latestChapterAtEpochMillis)
        }

    @Test
    fun `viewing the list clears the new chapters and raises the total`() =
        runTest {
            library.seed(testNewEntry("a", known = 10), newCount = 4)
            val series = SeriesRef("ext", "a")

            library.noteViewed(series, 12)

            assertEquals(0, library.get(series)?.newChapterCount)
            assertEquals(12, library.get(series)?.knownChapterCount)
        }

    @Test
    fun `categories refuse an empty and a duplicate name with the Flutter words`() =
        runTest {
            library.create("Action")

            val empty = library.create("   ")
            val dup = library.create(" action ")

            assertEquals("Category name cannot be empty", assertIs<AppError.InvalidInput>(assertIs<Outcome.Failure>(empty).error).message)
            assertEquals("A category named \"action\" already exists", assertIs<Outcome.Failure>(dup).error.message)
        }

    @Test
    fun `deleting a category takes its memberships and the titles stay`() =
        runTest {
            library.seed(testNewEntry("a"))
            val shelf = library.create("Action").value()
            library.assign(listOf(SeriesRef("ext", "a")), setOf(shelf.id), emptySet())

            library.delete(shelf.id)

            assertEquals(emptySet(), library.get(SeriesRef("ext", "a"))?.categoryIds)
            assertEquals(1, library.observeCount().first())
        }

    @Test
    fun `the tri state membership tells none some and all`() =
        runTest {
            library.seed(testNewEntry("a"))
            library.seed(testNewEntry("b"))
            val all = library.create("All").value()
            val some = library.create("Some").value()
            val none = library.create("None").value()
            val both = listOf(SeriesRef("ext", "a"), SeriesRef("ext", "b"))
            library.assign(both, setOf(all.id), emptySet())
            library.assign(listOf(both.first()), setOf(some.id), emptySet())

            val membership = library.membership(both).value()

            assertEquals(CategoryMembership.All, membership[all.id])
            assertEquals(CategoryMembership.Some, membership[some.id])
            assertEquals(CategoryMembership.None, membership[none.id])
        }

    @Test
    fun `a custom order puts placed titles first in the order the reader gave`() =
        runTest {
            library.seed(testNewEntry("a", title = "Alpha"))
            library.seed(testNewEntry("b", title = "Beta"))
            library.seed(testNewEntry("c", title = "Gamma"))
            val shelf = library.create("Mine").value()
            val titles = listOf(SeriesRef("ext", "a"), SeriesRef("ext", "b"), SeriesRef("ext", "c"))
            library.assign(titles, setOf(shelf.id), emptySet())
            library.setOrder(shelf.id, listOf(SeriesRef("ext", "c"), SeriesRef("ext", "a")))

            val page =
                library
                    .page(
                        LibraryQuery(scope = LibraryScope.Shelf(shelf.id), order = LibraryOrder.Custom(false)),
                        null,
                        10,
                    ).value()

            assertEquals(listOf("c", "a", "b"), ids(page.rows))
        }

    @Test
    fun `update candidates come longest unchecked first`() =
        runTest {
            library.seed(testNewEntry("a"))
            library.seed(testNewEntry("b"))
            library.markChecked(listOf(SeriesRef("ext", "a")), 500L)

            val candidates = library.updateCandidates().value()

            assertEquals(listOf("b", "a"), candidates.map { it.series.mangaId })
        }

    @Test
    fun `read marks write through and record their calls`() =
        runTest {
            val marks = FakeReadMarks()
            val series = SeriesRef("ext", "a")

            assertEquals(2, marks.markRead(series, listOf("c1", "c2"), ReadOrigin.Manual).value())
            assertEquals(1, marks.markUnread(series, listOf("c1")).value())

            assertEquals(setOf("c2"), marks.observe(series).first().readChapterIds)
            assertEquals(listOf("read ext:a c1,c2", "unread ext:a c1"), marks.calls)
        }

    @Test
    fun `history keeps one row per chapter and carries its reading time forward`() =
        runTest {
            val history = FakeReadingHistory(clock = { 500L })
            val series = SeriesRef("ext", "a")

            fun session(progress: Double) =
                ReadingSession(series, "c1", "Ext", "Solo", "Chapter 1", 0, 1.0, progress, false, null, sourceAlwaysIncognito = false)

            history.record(session(0.2))
            history.addReadingTime(ChapterRef(series, "c1"), 4_000L, false)
            history.record(session(0.6))

            val rows = history.recordsFor(series)
            assertEquals(1, rows.size)
            assertEquals(0.6, rows.single().progressFraction)
            assertEquals(4_000L, rows.single().timeReadMs)
        }

    @Test
    fun `incognito writes nothing and a removal banks the time and can be undone`() =
        runTest {
            val incognito = FakeIncognitoSession()
            val history = FakeReadingHistory(incognito = incognito)
            val series = SeriesRef("ext", "a")
            val session = ReadingSession(series, "c1", "Ext", "Solo", "Chapter 1", 0, 1.0, 0.5, false, null, sourceAlwaysIncognito = false)

            incognito.set(true)
            assertEquals(RecordResult.Incognito, history.record(session).value())
            incognito.set(false)
            assertEquals(RecordResult.Recorded, history.record(session).value())
            history.addReadingTime(ChapterRef(series, "c1"), 3_000L, false)

            val removal = history.removeTitle(series).value()
            assertEquals(3_000L, removal.bankedTimeMs)
            assertEquals(3_000L, history.totalTimeReadMs.first())
            assertTrue(history.recordsFor(series).isEmpty())

            history.restore(removal)
            assertEquals(1, history.recordsFor(series).size)
            assertEquals(3_000L, history.totalTimeReadMs.first())
        }

    @Test
    fun `clearing everything zeroes the bank and undo gives it back`() =
        runTest {
            val history = FakeReadingHistory()
            history.seed(testHistoryRecord(chapterId = "c1", timeReadMs = 1_000L))
            history.removeTitle(SeriesRef("ext", "m1"))

            val removal = history.clear(HistoryClearRange.Everything, nowEpochMillis = 10L, startOfTodayEpochMillis = 0L).value()

            assertEquals(1_000L, removal.zeroedBankMs)
            assertEquals(0L, history.totalTimeReadMs.first())
            history.restore(removal)
            assertEquals(1_000L, history.totalTimeReadMs.first())
        }

    @Test
    fun `the anchor is the furthest chapter and not the newest`() =
        runTest {
            val history = FakeReadingHistory()
            history.seed(
                testHistoryRecord(chapterId = "far", number = 9.0, at = 100L),
                testHistoryRecord(chapterId = "late", number = 2.0, at = 900L),
            )

            assertEquals("far", history.anchorFor(SeriesRef("ext", "m1"))?.chapterId)
        }

    @Test
    fun `an update runner records its requests and holds a run on its gate`() =
        runTest {
            val runner = FakeLibraryUpdateRunner()

            val outcome =
                runner.run(
                    moe.boundless.core.model.library
                        .LibraryUpdateRequest(moe.boundless.core.model.library.UpdateTrigger.Manual),
                )

            assertIs<Outcome.Success<*>>(outcome)
            assertEquals(1, runner.requests.size)
        }

    @Test
    fun `sorting keys reach the fake page`() =
        runTest {
            library.seed(testNewEntry("a", title = "Alpha", known = 3))
            library.seed(testNewEntry("b", title = "Beta", known = 9))

            val page = library.page(LibraryQuery(order = LibraryOrder.By(LibrarySortKey.ChapterCount, descending = true)), null, 10).value()

            assertEquals(listOf("b", "a"), ids(page.rows))
        }

    @Test
    fun `the saved keys are the list keys of every saved title`() =
        runTest {
            library.seed(testNewEntry("a", sourceId = "one"))
            library.seed(testNewEntry("series:2", sourceId = "two"))

            assertEquals(setOf("one:a", "two:series:2"), library.observeSavedKeys().first())
        }

    @Test
    fun `the saved keys emit again only when the set changes`() =
        runTest {
            val seen = mutableListOf<Set<String>>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { library.observeSavedKeys().collect { seen += it } }
            library.add(testNewEntry("a"))
            library.setPinned(listOf(SeriesRef("ext", "a")), true)
            library.setReadStats(SeriesRef("ext", "a"), readCount = 2)
            library.add(testNewEntry("b"))
            library.remove(listOf(SeriesRef("ext", "a")))

            assertEquals(listOf(emptySet(), setOf("ext:a"), setOf("ext:a", "ext:b"), setOf("ext:b")), seen)
        }

    @Test
    fun `changes says nothing on collection`() =
        runTest {
            library.seed(testNewEntry("a"))
            val ticks = mutableListOf<Unit>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { library.changes.collect { ticks += it } }

            assertEquals(0, ticks.size)
        }

    @Test
    fun `changes ticks on a pin a read mark a new chapter count a history tick and a shelf option`() =
        runTest {
            val series = SeriesRef("ext", "a")
            library.seed(testNewEntry("a", known = 10))
            val shelf = library.create("Action").value()
            val ticks = mutableListOf<Unit>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { library.changes.collect { ticks += it } }

            library.setPinned(listOf(series), true)
            assertEquals(1, ticks.size, "pin")
            library.setReadStats(series, readCount = 1)
            assertEquals(2, ticks.size, "read mark")
            library.setReadStats(series, readCount = 1, lastReadAtEpochMillis = 900L, openFraction = 0.4)
            assertEquals(3, ticks.size, "history tick")
            library.applyObservations(listOf(ChapterObservation(series, 12, null, null)), 100L)
            assertEquals(4, ticks.size, "new chapter count")
            library.setOptions(shelf.id, CategoryOptions(trackUpdates = false, CategorySortMode.Title, false, true))
            assertEquals(5, ticks.size, "shelf option")
            library.assign(listOf(series), setOf(shelf.id), emptySet())
            assertEquals(6, ticks.size, "membership")
        }

    @Test
    fun `changes ticks again for a write that changes nothing a page shows`() =
        runTest {
            library.seed(testNewEntry("a"))
            val ticks = mutableListOf<Unit>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { library.changes.collect { ticks += it } }

            library.markChecked(listOf(SeriesRef("ext", "a")), 5L)
            library.markChecked(listOf(SeriesRef("ext", "a")), 5L)

            assertEquals(2, ticks.size)
        }

    @Test
    fun `a change of shelves moves the updated time of the titles that changed and pinning does not`() =
        runTest {
            var now = 100L
            val clocked = FakeLibrary(clock = { now })
            val a = SeriesRef("ext", "a")
            val b = SeriesRef("ext", "b")
            clocked.seed(testNewEntry("a"), added = 100L)
            clocked.seed(testNewEntry("b"), added = 100L)
            val shelf = clocked.create("Action").value()

            now = 500L
            clocked.setPinned(listOf(a, b), true)
            clocked.assign(listOf(a), setOf(shelf.id), emptySet())
            clocked.assign(listOf(a), setOf(shelf.id), emptySet())

            assertEquals(500L, clocked.get(a)?.updatedAtEpochMillis)
            assertEquals(100L, clocked.get(b)?.updatedAtEpochMillis)
        }

    @Test
    fun `a rule that hides many titles gives a short page with a cursor and asking again continues`() =
        runTest {
            val bounded = FakeLibrary(scanLimit = 3)
            for (index in 1..8) bounded.seed(testNewEntry("m$index", title = "T$index"))
            val onlyLast = LibraryVisibility { it.series.mangaId == "m8" }

            val first = bounded.page(LibraryQuery(), null, 60, onlyLast).value()
            val second = bounded.page(LibraryQuery(), first.next, 60, onlyLast).value()
            val third = bounded.page(LibraryQuery(), second.next, 60, onlyLast).value()

            assertEquals(emptyList(), ids(first.rows))
            assertNotNull(first.next)
            assertEquals(emptyList(), ids(second.rows))
            assertNotNull(second.next)
            assertEquals(listOf("m8"), ids(third.rows))
            assertNull(third.next)
        }

    @Test
    fun `a full page that leaves unread rows behind keeps a cursor even when they are hidden`() =
        runTest {
            library.seed(testNewEntry("a", title = "A"))
            library.seed(testNewEntry("b", title = "B"))

            val first = library.page(LibraryQuery(), null, 1, LibraryVisibility { it.series.mangaId == "a" }).value()
            val second = library.page(LibraryQuery(), first.next, 1, LibraryVisibility { it.series.mangaId == "a" }).value()

            assertEquals(listOf("a"), ids(first.rows))
            assertNotNull(first.next)
            assertEquals(emptyList(), ids(second.rows))
            assertNull(second.next)
        }

    @Test
    fun `the downloaded and tracked chips with nothing marked give an empty last page`() =
        runTest {
            val bounded = FakeLibrary(scanLimit = 1)
            for (index in 1..5) bounded.seed(testNewEntry("m$index"))

            val downloaded = bounded.page(LibraryQuery(progress = LibraryProgressFilter.Downloaded), null, 60).value()
            val tracked = bounded.page(LibraryQuery(progress = LibraryProgressFilter.Tracked), null, 60).value()

            assertEquals(emptyList(), downloaded.rows)
            assertNull(downloaded.next)
            assertEquals(emptyList(), tracked.rows)
            assertNull(tracked.next)
        }

    @Test
    fun `a session carries the rating of the title into its history row`() =
        runTest {
            val history = FakeReadingHistory()
            val series = SeriesRef("ext", "a")

            history.record(
                ReadingSession(series, "c1", "Ext", "Solo", "Chapter 1", 0, 1.0, 0.5, false, null, false, ContentRating.Mature),
            )

            assertEquals(ContentRating.Mature, history.recordsFor(series).single().contentRating)
        }
}
