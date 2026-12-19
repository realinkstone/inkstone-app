package moe.boundless.feature.library.screen

import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.library.LibrarySort
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryTabKind
import moe.boundless.feature.library.LibraryUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LibraryRailTest {
    private val all = LibraryUiState.ALL_TAB_ID
    private val uncategorized = LibraryUiState.UNCATEGORIZED_TAB_ID

    private val LibraryFixture.tabIds: List<String> get() = state.tabs.map { it.id }

    @Test
    fun `the rail is All alone when no shelf exists`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()

            assertEquals(listOf(all), f.tabIds)
            assertEquals(
                3,
                f.state.tabs
                    .single()
                    .titleCount,
            )
            assertEquals(
                LibraryTabKind.All,
                f.state.tabs
                    .single()
                    .kind,
            )
            assertEquals(3, f.state.totalTitles)
        }

    @Test
    fun `the rail lists Uncategorized and the shelves shown with their counts`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            val reading = f.shelf("Reading")
            val later = f.shelf("Later")
            f.library.seed(entry("a", categoryIds = setOf(reading.id)))
            f.library.seed(entry("b", categoryIds = setOf(reading.id, later.id)))
            f.library.seed(entry("c"))
            f.settle()

            assertEquals(listOf(all, uncategorized, reading.id, later.id), f.tabIds)
            assertEquals(listOf(3, 1, 2, 1), f.state.tabs.map { it.titleCount })
            assertEquals(
                listOf(
                    LibraryTabKind.All,
                    LibraryTabKind.Uncategorized,
                    LibraryTabKind.Shelf,
                    LibraryTabKind.Shelf,
                ),
                f.state.tabs.map {
                    it.kind
                },
            )
            assertEquals("Reading", f.state.tabs[2].name)
            assertNull(f.state.tabs[0].name)
        }

    @Test
    fun `Uncategorized is left out when every title is on a shelf`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            val reading = f.shelf("Reading")
            f.library.seed(entry("a", categoryIds = setOf(reading.id)))
            f.settle()

            assertEquals(listOf(all, reading.id), f.tabIds)
        }

    @Test
    fun `a shelf that is not shown in the library is left off the rail`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            val reading = f.shelf("Reading")
            val hidden = f.shelf("Hidden")
            f.library.setOptions(hidden.id, CategoryOptions(true, CategorySortMode.LibraryDefault, false, showInLibrary = false))
            f.library.seed(entry("a", categoryIds = setOf(reading.id, hidden.id)))
            f.settle()

            assertEquals(listOf(all, reading.id), f.tabIds)
        }

    @Test
    fun `with no shelf shown the rail is All alone even with the All tab off`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, settings = LibrarySettings(showAllTab = false))
            val hidden = f.shelf("Hidden")
            f.library.setOptions(hidden.id, CategoryOptions(true, CategorySortMode.LibraryDefault, false, showInLibrary = false))
            f.library.seed(entry("a"))
            f.settle()

            assertEquals(listOf(all), f.tabIds)
            assertEquals(listOf("a"), f.state.cards.map { it.series.mangaId })
        }

    @Test
    fun `turning the All tab off drops it while a shelf is shown and the first tab is selected`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, settings = LibrarySettings(showAllTab = false))
            val reading = f.shelf("Reading")
            f.library.seed(entry("a", categoryIds = setOf(reading.id)))
            f.library.seed(entry("b"))
            f.settle()

            assertEquals(listOf(uncategorized, reading.id), f.tabIds)
            assertEquals(uncategorized, f.state.selectedTabId)
            assertEquals(listOf("b"), f.state.cards.map { it.series.mangaId })
        }

    @Test
    fun `a selected tab that the rail drops resets to the first tab and lists again`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            val reading = f.shelf("Reading")
            f.library.seed(entry("a", categoryIds = setOf(reading.id)))
            f.library.seed(entry("b"))
            f.send(LibraryEvent.SelectTab(reading.id))
            assertEquals(reading.id, f.state.selectedTabId)
            assertEquals(listOf("a"), f.state.cards.map { it.series.mangaId })

            f.library.delete(reading.id)
            f.settle()

            assertEquals(all, f.state.selectedTabId)
            assertEquals(listOf("a", "b"), f.state.cards.map { it.series.mangaId })
        }

    @Test
    fun `a shelf hidden from the rail while selected resets the tab`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            val reading = f.shelf("Reading")
            f.library.seed(entry("a", categoryIds = setOf(reading.id)))
            f.library.seed(entry("b"))
            f.send(LibraryEvent.SelectTab(reading.id))

            f.library.setOptions(reading.id, CategoryOptions(true, CategorySortMode.LibraryDefault, false, showInLibrary = false))
            f.settle()

            assertEquals(all, f.state.selectedTabId)
        }

    @Test
    fun `SelectTab ignores an id the rail does not offer`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(2)
            f.settle()
            val calls = f.library.pageCalls

            f.send(LibraryEvent.SelectTab("nope"))

            assertEquals(all, f.state.selectedTabId)
            assertEquals(calls, f.library.pageCalls)
        }

    @Test
    fun `selecting Uncategorized lists the titles on no shelf`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            val reading = f.shelf("Reading")
            f.library.seed(entry("a", categoryIds = setOf(reading.id)))
            f.library.seed(entry("b"))
            f.library.seed(entry("c"))
            f.send(LibraryEvent.SelectTab(uncategorized))

            assertEquals(listOf("b", "c"), f.state.cards.map { it.series.mangaId })
        }

    @Test
    fun `a shelf with its own sort uses it and the other tabs use the Library sort`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, settings = LibrarySettings(sort = LibrarySort(LibrarySortKey.DateAdded, descending = false)))
            val reading = f.shelf("Reading")
            f.library.seed(entry("a", title = "Alpha", categoryIds = setOf(reading.id)), added = 30)
            f.library.seed(entry("b", title = "Bravo", categoryIds = setOf(reading.id)), added = 20)
            f.library.seed(entry("c", title = "Charlie", categoryIds = setOf(reading.id)), added = 10)
            f.settle()
            assertEquals(listOf("c", "b", "a"), f.state.cards.map { it.series.mangaId })
            assertEquals(LibrarySortKey.DateAdded, f.state.sort.key)

            f.library.setOptions(reading.id, CategoryOptions(true, CategorySortMode.Title, sortDescending = true, showInLibrary = true))
            f.send(LibraryEvent.SelectTab(reading.id))

            assertEquals(listOf("c", "b", "a"), f.state.cards.map { it.series.mangaId })
            assertEquals(LibrarySort(LibrarySortKey.Title, descending = true), f.state.sort)

            f.send(LibraryEvent.SelectTab(all))
            assertEquals(listOf("c", "b", "a"), f.state.cards.map { it.series.mangaId })
            assertEquals(LibrarySort(LibrarySortKey.DateAdded, descending = false), f.state.sort)
        }

    @Test
    fun `a shelf on custom order lists its placed titles in the stored order`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            val reading = f.shelf("Reading")
            for (id in listOf("a", "b", "c", "d")) f.library.seed(entry(id, title = "T $id", categoryIds = setOf(reading.id)))
            f.library.setOptions(reading.id, CategoryOptions(true, CategorySortMode.CustomOrder, false, true))
            f.library.setOrder(reading.id, listOf(seriesOf("c"), seriesOf("a")))
            f.send(LibraryEvent.SelectTab(reading.id))

            assertEquals(listOf("c", "a", "b", "d"), f.state.cards.map { it.series.mangaId })
            assertEquals(LibrarySort(), f.state.sort)
        }
}
