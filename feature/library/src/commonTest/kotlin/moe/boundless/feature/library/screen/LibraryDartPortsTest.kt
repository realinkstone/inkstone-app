package moe.boundless.feature.library.screen

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestDispatcher
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryFilters
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.library.LibraryEmptyReason
import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The state rules of the Dart library screen tests (`library_browsing_screen_test`, `library_badges_test`,
 * `library_card_modes_test`). Widget geometry, the health banner and the context menu are not this holder's.
 */
class LibraryDartPortsTest {
    private fun LibraryFixture.ids(): List<String> = state.cards.map { it.series.mangaId }

    // library_browsing_screen_test, group Filters sheet

    @Test
    fun `a status narrows the list and the filter count counts it`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("1", title = "Alpha", status = "Ongoing"))
            f.library.seed(entry("2", title = "Bravo", status = "Completed"))
            f.library.seed(entry("3", title = "Charlie", status = "Ongoing"))
            f.settle()
            assertEquals(listOf("1", "2", "3"), f.ids())

            f.send(LibraryEvent.ToggleStatus(MangaStatus.Completed))

            assertEquals(listOf("2"), f.ids())
            val narrowing = f.state.narrowing
            assertEquals(1, LibraryFilters(narrowing.sourceIds, narrowing.statuses, narrowing.contentType).activeCount)
        }

    @Test
    fun `facets and the chips combine and each counts once`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, sources = listOf(testInstalled(SRC), testInstalled("other")))
            f.library.seed(entry("1", title = "Alpha", status = "Ongoing", known = 5))
            f.library.seed(entry("2", title = "Bravo", status = "Completed", known = 5))
            f.library.seed(entry("3", title = "Charlie", status = "Ongoing", known = 5, source = "other"))
            f.library.setReadStats(seriesOf("1"), readCount = 2)
            f.settle()

            f.send(LibraryEvent.ToggleStatus(MangaStatus.Ongoing))
            f.send(LibraryEvent.ToggleSource(SRC))
            f.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.Started))

            assertEquals(listOf("1"), f.ids())
            val narrowing = f.state.narrowing
            assertEquals(2, LibraryFilters(narrowing.sourceIds, narrowing.statuses, narrowing.contentType).activeCount)
        }

    @Test
    fun `no match offers Clear Filters and clearing brings the titles back`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, settings = LibrarySettings(contentType = LibraryContentType.Novels))
            f.library.seed(entry("1", title = "Alpha"))
            f.settle()

            assertTrue(f.state.cards.isEmpty())
            assertEquals(LibraryEmptyReason.NoMatches, f.state.emptyReason)
            assertTrue(f.state.narrowing.isNarrowing)

            f.send(LibraryEvent.ClearFilters)

            assertEquals(
                LibraryContentType.All,
                f.preferences.settings
                    .first()
                    .contentType,
            )
            assertEquals(listOf("1"), f.ids())
            assertNull(f.state.emptyReason)
        }

    @Test
    fun `the Show Continue Reading switch is a saved look setting`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("r1", title = "Reading One", known = 10))
            f.library.setReadStats(seriesOf("r1"), readCount = 3, lastReadAtEpochMillis = 9)
            f.settle()
            assertEquals(listOf("r1"), f.state.continueReading.map { it.series.mangaId })

            f.preferences.update { it.copy(showContinueRail = false) }
            f.settle()

            assertEquals(false, f.state.look.showContinueRail)
            assertTrue(f.state.continueReading.isEmpty())
            assertEquals(listOf("r1"), f.ids())

            f.preferences.update { it.copy(showContinueRail = true) }
            f.settle()
            assertEquals(listOf("r1"), f.state.continueReading.map { it.series.mangaId })
        }

    // library_browsing_screen_test, group Show Filter Chips: covered by LibraryEventsTest (turning the filter chips off).

    // library_browsing_screen_test, group Continue Reading rail

    private fun continueFixture(dispatcher: TestDispatcher): LibraryFixture {
        val f = LibraryFixture(dispatcher)
        f.library.seed(entry("r1", title = "Reading One", known = 10))
        f.library.seed(entry("r2", title = "Reading Two", known = 10), newCount = 2)
        f.library.seed(entry("p", title = "Pinned Only", known = 10), pinned = true)
        f.library.seed(entry("d", title = "Finished", known = 3))
        f.library.seed(entry("m", title = "Mature Read", known = 10))
        f.library.setReadStats(seriesOf("r1"), readCount = 3, lastReadAtEpochMillis = 900)
        f.library.setReadStats(seriesOf("r2"), readCount = 4, lastReadAtEpochMillis = 300)
        f.library.setReadStats(seriesOf("d"), readCount = 3, lastReadAtEpochMillis = 100)
        f.library.setReadStats(seriesOf("m"), readCount = 1)
        return f
    }

    @Test
    fun `the rail lists unfinished titles with the one read last first`() =
        runScreenTest { dispatcher ->
            val f = continueFixture(dispatcher)
            f.settle()

            // Reading Two has new chapters but was read less recently. A title with read chapters and no history goes last.
            assertEquals(listOf("r1", "r2", "m"), f.state.continueReading.map { it.series.mangaId })
            assertEquals(listOf(300, 400, 100), f.state.continueReading.map { it.progressPermille })
        }

    @Test
    fun `the rail is hidden while the title search or a filter narrows the list and returns after`() =
        runScreenTest { dispatcher ->
            val f = continueFixture(dispatcher)
            f.settle()
            assertEquals(3, f.state.continueReading.size)

            f.send(LibraryEvent.Search("reading"))
            assertTrue(f.state.continueReading.isEmpty())
            f.send(LibraryEvent.Search(""))
            assertEquals(3, f.state.continueReading.size)

            f.send(LibraryEvent.ToggleStatus(MangaStatus.Ongoing))
            assertTrue(f.state.continueReading.isEmpty())
            f.send(LibraryEvent.ClearFilters)
            assertEquals(3, f.state.continueReading.size)
        }

    @Test
    fun `the rail shows on the All tab only`() =
        runScreenTest { dispatcher ->
            val f = continueFixture(dispatcher)
            val shelf = f.shelf("Shelf")
            f.library.assign(listOf(seriesOf("r1")), add = setOf(shelf.id), remove = emptySet())
            f.settle()
            assertEquals(3, f.state.continueReading.size)

            f.send(LibraryEvent.SelectTab(shelf.id))
            assertTrue(f.state.continueReading.isEmpty())
            f.send(LibraryEvent.SelectTab("all"))
            assertEquals(3, f.state.continueReading.size)
        }

    // library_badges_test and library_card_modes_test: what a card says

    @Test
    fun `a card carries the pin the status the counts and the progress a view draws`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a", title = "Series A", status = "Completed", known = 40), pinned = true, newCount = 2)
            f.library.seed(entry("b", title = "Series B"))
            f.library.setReadStats(seriesOf("a"), readCount = 10)
            f.settle()

            val a = f.state.cards.first { it.series.mangaId == "a" }
            assertTrue(a.pinned)
            assertEquals(MangaStatus.Completed, a.status)
            assertEquals(40, a.knownChapters)
            assertEquals(10, a.readChapters)
            assertEquals(30, a.unreadChapters)
            assertEquals(250, a.progressPermille)
            assertEquals(2, a.newChapters)
            assertEquals("ext", a.sourceLabel)
            assertEquals("https://cdn.example.com/a.jpg", a.cover?.url)
            assertEquals(SRC, a.cover?.sourceId)

            val b = f.state.cards.first { it.series.mangaId == "b" }
            assertNull(b.knownChapters)
            assertNull(b.progressPermille)
            assertEquals(0, b.unreadChapters)
            assertEquals(MangaStatus.Unknown, b.status)
            assertEquals(false, b.pinned)
            assertEquals("a", f.ids().first())
        }

    @Test
    fun `a blank cover address is no cover`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(
                entry("a").let { it.copy(coverUrl = "  ") },
            )
            f.settle()

            assertNull(
                f.state.cards
                    .single()
                    .cover,
            )
        }

    @Test
    fun `every display mode and progress readout is a saved look`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(2)
            f.settle()

            for (mode in LibraryDisplayMode.entries) {
                f.send(LibraryEvent.SetDisplayMode(mode))
                assertEquals(mode, f.state.look.displayMode)
                assertEquals(
                    mode,
                    f.preferences.settings
                        .first()
                        .displayMode,
                )
            }
            for (readout in LibraryProgressReadout.entries) {
                f.send(LibraryEvent.SetProgressReadout(readout))
                assertEquals(readout, f.state.look.progressReadout)
            }
            assertEquals(2, f.state.cards.size)
        }

    @Test
    fun `selecting counts the picked titles in every display mode`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()

            for (mode in LibraryDisplayMode.entries) {
                f.send(LibraryEvent.SetDisplayMode(mode))
                f.send(LibraryEvent.StartSelection("ext:t000"))
                assertEquals(1, f.state.selection.count)
                f.send(LibraryEvent.ToggleSelected("ext:t001"))
                assertEquals(2, f.state.selection.count)
                f.send(LibraryEvent.ClearSelection)
            }
        }
}
