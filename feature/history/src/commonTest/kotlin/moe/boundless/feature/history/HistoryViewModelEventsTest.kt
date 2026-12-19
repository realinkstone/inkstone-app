package moe.boundless.feature.history

import kotlinx.coroutines.flow.first
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryLibraryScope
import moe.boundless.core.model.library.HistorySettings
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.core.tracing.TraceNames
import moe.boundless.feature.history.grouping.HistoryFixture
import moe.boundless.feature.history.grouping.SRC
import moe.boundless.feature.history.grouping.daysAgo
import moe.boundless.feature.history.grouping.hoursAgo
import moe.boundless.feature.history.grouping.rec
import moe.boundless.feature.history.grouping.runHistoryTest
import moe.boundless.feature.history.grouping.seriesOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HistoryViewModelEventsTest {
    @Test
    fun `the holder is loading until the stores answer and then ready`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Alpha", hoursAgo(1)))

            assertEquals(HistoryPhase.Loading, f.state.phase)
            assertTrue(f.state.sections.isEmpty())

            f.settle()

            assertEquals(HistoryPhase.Ready, f.state.phase)
            assertEquals(listOf("Alpha"), f.titles)
            assertEquals(1, f.state.titleCount)
        }

    @Test
    fun `the first load is traced from creation and ended once when the list is ready`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Alpha", hoursAgo(1)))
            f.vm
            assertEquals(listOf("begin ${TraceNames.SCREEN_HISTORY}"), f.tracer.events)

            f.settle()
            f.send(HistoryEvent.Search("al"))

            assertEquals(listOf("begin ${TraceNames.SCREEN_HISTORY}", "end ${TraceNames.SCREEN_HISTORY}"), f.tracer.events)
        }

    @Test
    fun `leaving before the list is ready still ends the span`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.vm
            f.clear()

            assertEquals(listOf("begin ${TraceNames.SCREEN_HISTORY}", "end ${TraceNames.SCREEN_HISTORY}"), f.tracer.events)
        }

    @Test
    fun `nothing read reads as an empty history`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.settle()

            assertEquals(HistoryPhase.Ready, f.state.phase)
            assertEquals(HistoryEmptyReason.NoHistory, f.state.emptyReason)
            assertTrue(f.state.sections.isEmpty())
        }

    @Test
    fun `the rows are grouped by day`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Today", hoursAgo(1)), rec("Yesterday", hoursAgo(20)), rec("Older", daysAgo(9)))
            f.settle()

            assertEquals(
                listOf<RecencyBucket?>(RecencyBucket.Today, RecencyBucket.Yesterday, RecencyBucket.LastWeek),
                f.state.sections.map { it.bucket },
            )
        }

    @Test
    fun `the grouping runs on the default lane`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Alpha", hoursAgo(1)))
            f.settle()

            assertTrue(f.defaultLane.dispatched > 0)
            assertEquals(listOf("Alpha"), f.titles)
        }

    // Search and facets

    @Test
    fun `the search narrows the list to a title and a chapter label and echoes its text`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Alpha", hoursAgo(1), label = "Chapter 3"), rec("Bravo", hoursAgo(2), label = "The Bridge"))
            f.settle()

            f.send(HistoryEvent.Search("BRA"))
            assertEquals(listOf("Bravo"), f.titles)
            assertEquals("BRA", f.state.search)

            f.send(HistoryEvent.Search("chapter 3"))
            assertEquals(listOf("Alpha"), f.titles)

            f.send(HistoryEvent.Search(""))
            assertEquals(listOf("Alpha", "Bravo"), f.titles)
        }

    @Test
    fun `a search that matches nothing says no matches and clearing the filters brings the list back`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Alpha", hoursAgo(1)))
            f.settle()

            f.send(HistoryEvent.Search("zzz"))
            assertEquals(HistoryEmptyReason.NoMatches, f.state.emptyReason)
            assertTrue(f.state.sections.isEmpty())

            f.send(HistoryEvent.ClearFilters)
            assertNull(f.state.emptyReason)
            assertEquals("", f.state.search)
            assertEquals(listOf("Alpha"), f.titles)
        }

    @Test
    fun `the facets narrow the list and the pills and counts stay`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(
                rec("Comic", hoursAgo(1)),
                rec("Book", hoursAgo(2), source = "gutenberg", novel = true),
                rec("Down", hoursAgo(3), source = "asura"),
            )
            f.downloads.download(seriesOf("Down", "asura"))
            f.save(seriesOf("Comic"))
            f.settle()
            val pills = f.state.sourcePills
            val counts = f.state.facetCounts

            f.send(HistoryEvent.SetContentType(LibraryContentType.Novels))
            assertEquals(listOf("Book"), f.titles)
            f.send(HistoryEvent.SetContentType(LibraryContentType.All))

            f.send(HistoryEvent.SetLibraryScope(HistoryLibraryScope.InLibrary))
            assertEquals(listOf("Comic"), f.titles)
            f.send(HistoryEvent.SetLibraryScope(HistoryLibraryScope.NotInLibrary))
            assertEquals(listOf("Book", "Down"), f.titles)
            f.send(HistoryEvent.SetLibraryScope(HistoryLibraryScope.Any))

            f.send(HistoryEvent.SetDownloadedOnly(true))
            assertEquals(listOf("Down"), f.titles)
            f.send(HistoryEvent.SetDownloadedOnly(false))

            f.send(HistoryEvent.ToggleSource("gutenberg"))
            assertEquals(listOf("Book"), f.titles)
            f.send(HistoryEvent.ToggleSource("asura"))
            assertEquals(listOf("Book", "Down"), f.titles)
            assertEquals(setOf("gutenberg", "asura"), f.state.filters.sourceIds)
            f.send(HistoryEvent.ToggleSource("gutenberg"))
            f.send(HistoryEvent.ToggleSource("asura"))
            assertEquals(3, f.titles.size)
            assertTrue(
                f.state.filters.sourceIds
                    .isEmpty(),
            )

            assertEquals(pills, f.state.sourcePills)
            assertEquals(counts, f.state.facetCounts)
        }

    @Test
    fun `the facets combine and clearing drops them all`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Comic", hoursAgo(1)), rec("Other", hoursAgo(2), source = "asura"))
            f.save(seriesOf("Comic"))
            f.settle()

            f.send(HistoryEvent.SetLibraryScope(HistoryLibraryScope.InLibrary))
            f.send(HistoryEvent.ToggleSource("asura"))
            assertEquals(HistoryEmptyReason.NoMatches, f.state.emptyReason)
            assertTrue(f.state.filters.isNarrowing)

            f.send(HistoryEvent.ClearFilters)
            assertEquals(HistoryFilters(), f.state.filters)
            assertEquals(listOf("Comic", "Other"), f.titles)
        }

    @Test
    fun `the pills and counts describe the titles the rules show`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("A", hoursAgo(1)), rec("B", hoursAgo(2), source = "asura"), rec("B", hoursAgo(3), source = "asura", chapter = "c2"))
            f.settle()

            assertEquals(
                listOf("asura" to 1, SRC to 1),
                f.state.sourcePills
                    .map { it.sourceId to it.titleCount }
                    .sortedBy { it.first },
            )
            assertEquals(2, f.state.facetCounts.comics)
            assertEquals(2, f.state.facetCounts.notInLibrary)
        }

    // Order and grouping

    @Test
    fun `the sort order is saved and applied`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Bravo", hoursAgo(1)), rec("Alpha", hoursAgo(2)))
            f.settle()
            assertEquals(listOf("Bravo", "Alpha"), f.titles)

            f.send(HistoryEvent.SetSortOrder(HistorySortOrder.TitleAscending))

            assertEquals(HistorySortOrder.TitleAscending, f.state.sortOrder)
            assertEquals(listOf("Alpha", "Bravo"), f.titles)
            assertNull(
                f.state.sections
                    .single()
                    .bucket,
            )
            assertEquals(
                HistorySortOrder.TitleAscending,
                f.preferences.settings
                    .first()
                    .sortOrder,
            )

            f.send(HistoryEvent.SetSortOrder(HistorySortOrder.TitleDescending))
            assertEquals(listOf("Bravo", "Alpha"), f.titles)
        }

    @Test
    fun `group by date is saved and drops the headers`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Alpha", hoursAgo(1)), rec("Bravo", daysAgo(9)))
            f.settle()
            assertEquals(2, f.state.sections.size)

            f.send(HistoryEvent.SetGroupByDate(false))

            assertFalse(f.state.groupByDate)
            assertEquals(1, f.state.sections.size)
            assertNull(
                f.state.sections
                    .single()
                    .bucket,
            )
            assertEquals(listOf("Alpha", "Bravo"), f.titles)
            assertFalse(
                f.preferences.settings
                    .first()
                    .groupByDate,
            )

            f.send(HistoryEvent.SetGroupByDate(true))
            assertEquals(2, f.state.sections.size)
        }

    @Test
    fun `the progress order lists the furthest along first`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(
                rec("Low", hoursAgo(1), progress = 0.2),
                rec("High", hoursAgo(2), progress = 0.9),
                rec("Done", hoursAgo(3), progress = 0.99),
            )
            f.settle()

            f.send(HistoryEvent.SetSortOrder(HistorySortOrder.Progress))

            assertEquals(listOf("Done", "High", "Low"), f.titles)
            assertEquals(listOf(1000, 900, 200), f.rows.map { it.progressPermille })
        }

    @Test
    fun `the saved order and grouping apply when the screen opens`() =
        runHistoryTest { dispatcher ->
            val f =
                HistoryFixture(dispatcher, settings = HistorySettings(sortOrder = HistorySortOrder.TitleDescending, groupByDate = false))
            f.read(rec("Alpha", hoursAgo(1)), rec("Bravo", daysAgo(9)))
            f.settle()

            assertEquals(HistorySortOrder.TitleDescending, f.state.sortOrder)
            assertFalse(f.state.groupByDate)
            assertEquals(listOf("Bravo", "Alpha"), f.titles)
        }

    @Test
    fun `a preference changed elsewhere applies at once`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Bravo", hoursAgo(1)), rec("Alpha", hoursAgo(2)))
            f.settle()

            f.preferences.update { it.copy(sortOrder = HistorySortOrder.TitleAscending) }
            f.settle()

            assertEquals(listOf("Alpha", "Bravo"), f.titles)
        }

    @Test
    fun `setting the order already in force writes nothing`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Alpha", hoursAgo(1)))
            f.settle()
            val builds = f.titleMarks.builds

            f.send(HistoryEvent.SetSortOrder(HistorySortOrder.LastRead))

            assertEquals(builds, f.titleMarks.builds)
        }

    // Expanding, revealing, navigating

    @Test
    fun `expanding a row lists the other chapters and collapsing empties them`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(
                rec("Solo", hoursAgo(5), number = 20.0),
                rec("Solo", hoursAgo(2), number = 18.0),
                rec("Solo", hoursAgo(9), number = 19.0),
            )
            f.settle()
            val key = f.rows.single().key
            assertEquals(2, f.rows.single().otherChapterCount)
            assertTrue(
                f.rows
                    .single()
                    .otherChapters
                    .isEmpty(),
            )

            f.send(HistoryEvent.ToggleExpanded(key))
            assertTrue(f.rows.single().expanded)
            assertEquals(
                listOf("c18", "c19"),
                f.rows
                    .single()
                    .otherChapters
                    .map { it.chapterId },
            )

            f.send(HistoryEvent.ToggleExpanded(key))
            assertFalse(f.rows.single().expanded)
            assertTrue(
                f.rows
                    .single()
                    .otherChapters
                    .isEmpty(),
            )
        }

    @Test
    fun `an expanded row stays expanded when a new chapter is read`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Solo", hoursAgo(5), number = 20.0), rec("Solo", hoursAgo(9), number = 19.0))
            f.settle()
            f.send(HistoryEvent.ToggleExpanded(f.rows.single().key))

            f.fakeHistory.record(
                ReadingSession(
                    series = seriesOf("Solo"),
                    chapterId = "c21",
                    sourceLabel = SRC,
                    title = "Solo",
                    chapterLabel = "Chapter 21",
                    chapterIndex = 20,
                    chapterNumber = 21.0,
                    progressFraction = 0.1,
                    isNovel = false,
                    coverUrl = null,
                    sourceAlwaysIncognito = false,
                ),
            )
            f.settle()

            val row = f.rows.single()
            assertTrue(row.expanded)
            assertEquals("c21", row.chapterId)
            assertEquals(listOf("c20", "c19"), row.otherChapters.map { it.chapterId })
        }

    @Test
    fun `expanding a row that is not listed does nothing`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Solo", hoursAgo(1)))
            f.settle()

            f.send(HistoryEvent.ToggleExpanded("nowhere:nothing"))

            assertFalse(f.rows.single().expanded)
        }

    @Test
    fun `opening the series page requests it and the view clears the request`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Solo", hoursAgo(1)))
            f.settle()

            f.send(HistoryEvent.OpenSeries(f.rows.single().key))
            val request = assertNotNull(f.state.navRequest)
            assertEquals(HistoryDestination.OpenSeries(seriesOf("Solo")), request.destination)

            f.send(HistoryEvent.NavHandled(request.id + 1))
            assertNotNull(f.state.navRequest)

            f.send(HistoryEvent.NavHandled(request.id))
            assertNull(f.state.navRequest)
        }

    @Test
    fun `opening the series page of a row that is not listed does nothing`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Solo", hoursAgo(1)))
            f.settle()

            f.send(HistoryEvent.OpenSeries("toonily:Other"))
            f.send(HistoryEvent.OpenSeries("not a key"))

            assertNull(f.state.navRequest)
        }

    @Test
    fun `two requests for the same place are two requests`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Solo", hoursAgo(1)))
            f.settle()
            val key = f.rows.single().key

            f.send(HistoryEvent.OpenSeries(key))
            val first = assertNotNull(f.state.navRequest).id
            f.send(HistoryEvent.OpenSeries(key))

            assertTrue(assertNotNull(f.state.navRequest).id > first)
        }

    // Failure

    @Test
    fun `a read that fails is a failed screen and retry reads again`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Alpha", hoursAgo(1)))
            f.history.failReads = 1
            f.settle()

            assertEquals(HistoryPhase.Failed, f.state.phase)
            assertEquals(ErrorKind.Storage, f.state.error?.kind)
            assertTrue(f.state.sections.isEmpty())

            f.send(HistoryEvent.Retry)

            assertEquals(HistoryPhase.Ready, f.state.phase)
            assertNull(f.state.error)
            assertEquals(listOf("Alpha"), f.titles)
            assertEquals(2, f.history.recordReads)
        }

    @Test
    fun `retry when nothing failed does nothing`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Alpha", hoursAgo(1)))
            f.settle()
            val reads = f.history.recordReads

            f.send(HistoryEvent.Retry)

            assertEquals(reads, f.history.recordReads)
        }

    @Test
    fun `a message is shown once and cleared by its id`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.settle()
            f.send(HistoryEvent.Clear(HistoryClearRange.Everything))
            val message = assertNotNull(f.state.message)

            f.send(HistoryEvent.MessageShown(message.id + 1))
            assertNotNull(f.state.message)

            f.send(HistoryEvent.MessageShown(message.id))
            assertNull(f.state.message)
        }

    @Test
    fun `an event that names a row that is not listed does nothing`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Solo", hoursAgo(1)))
            f.settle()
            val before = f.state

            f.send(HistoryEvent.Open("toonily:Other"))
            f.send(HistoryEvent.Resume("toonily:Other"))
            f.send(HistoryEvent.OpenChapter("toonily:Other", "c1"))
            f.send(HistoryEvent.RemoveChapter("toonily:Other", "c1"))
            f.send(HistoryEvent.RemoveTitle("toonily:Other"))
            f.send(HistoryEvent.RevealCover("toonily:Other"))

            assertEquals(before, f.state)
            assertTrue(f.history.writes.isEmpty())
        }
}
