package moe.boundless.integration

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibrarySort
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.libraryKey
import moe.boundless.feature.library.CategoriesEvent
import moe.boundless.feature.library.CategoryAssignEvent
import moe.boundless.feature.library.LibraryDestination
import moe.boundless.feature.library.LibraryEmptyReason
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryPhase
import moe.boundless.feature.library.LibraryTabKind
import moe.boundless.feature.library.LibraryUiState
import moe.boundless.feature.series.SeriesEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The Library tab over the real database, preferences and holders: a title saved from its page shows up as a card, and the
 * reader pins it, files it on a shelf made in Manage Categories, switches tabs, sorts, filters by the Unread chip and searches.
 * The site lists Berserk (six chapters), Vagabond (two) and Monster (one), and the source runs on real QuickJS.
 */
class LibraryFlowTest {
    private val berserk = libraryKey(Saved.berserk)
    private val vagabond = libraryKey(Saved.vagabond)
    private val monster = libraryKey(Saved.monster)

    private val LibraryUiState.keys: List<String> get() = cards.map { it.key }

    /** Opens the Library on an empty database, then saves the three titles from their pages, in the order a reader would. */
    private suspend fun RealGraph.openWithThreeSaved(): Screen<LibraryUiState, LibraryEvent> {
        installFlowSource()
        val library = libraryScreen()
        library.await("the empty library") { it.phase == LibraryPhase.Ready && it.emptyReason == LibraryEmptyReason.NoTitles }
        listOf(Saved.berserk, Saved.vagabond, Saved.monster).forEach { saveFromPage(it) }
        library.await("the three cards") { it.cards.size == 3 }
        return library
    }

    @Test
    fun `a library with nothing saved says so and a title saved from its page becomes a card`() =
        flowTest { graph ->
            graph.installFlowSource()
            val library = graph.libraryScreen()
            val empty = library.await("the empty library") { it.phase == LibraryPhase.Ready && it.emptyReason != null }
            assertEquals(LibraryEmptyReason.NoTitles, empty.emptyReason)
            assertEquals(listOf(LibraryUiState.ALL_TAB_ID), empty.tabs.map { it.id })

            val page = graph.series(Saved.berserk)
            page.awaitChapterList()
            page.send(SeriesEvent.ToggleLibrary)
            page.await("the heart") { it.library.inLibrary }

            // The card, the count of the rail and the source pills come from different reads, so wait for all of them.
            val shown = library.await("the card") { it.cards.size == 1 && it.totalTitles == 1 && it.sourcePills.isNotEmpty() }
            val card = shown.cards.single()
            assertEquals(berserk, card.key)
            assertEquals("Berserk", card.title)
            assertEquals("Flow Source", card.sourceLabel)
            assertEquals(FlowSource.CDN + "/covers/berserk.jpg", card.cover?.url)
            assertEquals(MangaStatus.Unknown, card.status)
            assertEquals(6, card.knownChapters)
            assertEquals(6, card.unreadChapters)
            assertEquals(0, card.readChapters)
            assertEquals(0, card.newChapters)
            assertFalse(card.pinned)
            assertFalse(card.coverBlurred)
            assertNull(shown.emptyReason)
            assertEquals(1, shown.totalTitles)
            assertEquals(1, shown.tabs.single().titleCount)
            assertEquals(listOf("Flow Source"), shown.sourcePills.map { it.label })
        }

    @Test
    fun `removing the title from its page takes the card away again`() =
        flowTest { graph ->
            val library = graph.openWithThreeSaved()
            val page = graph.series(Saved.vagabond)
            page.awaitChapterList()

            page.send(SeriesEvent.ToggleLibrary)

            val left = library.await("the card to go") { it.cards.size == 2 && it.totalTitles == 2 }
            assertEquals(listOf(berserk, monster), left.keys)
        }

    @Test
    fun `saved titles list by title and a pinned title leads`() =
        flowTest { graph ->
            val library = graph.openWithThreeSaved()
            assertEquals(listOf(berserk, monster, vagabond), library.state.keys)

            library.send(LibraryEvent.StartSelection(monster))
            library.await("selection mode") { it.selection.active && it.selection.keys == setOf(monster) }
            library.send(LibraryEvent.TogglePinSelected)

            val pinned = library.await("the pinned title first") { it.cards.firstOrNull()?.pinned == true }
            assertEquals(listOf(monster, berserk, vagabond), pinned.keys)
            assertFalse(pinned.selection.active)
            assertEquals("Pinned 1 title to the top.", pinned.message?.text)

            library.send(LibraryEvent.StartSelection(monster))
            library.await("selection mode again") { it.selection.active }
            library.send(LibraryEvent.TogglePinSelected)
            assertEquals(
                listOf(berserk, monster, vagabond),
                library
                    .await("the title to unpin") {
                        it.cards.none { card ->
                            card.pinned
                        }
                    }.keys,
            )
        }

    @Test
    fun `a shelf made in Manage Categories takes a title from the assignment sheet and becomes a tab`() =
        flowTest { graph ->
            val library = graph.openWithThreeSaved()
            val categories = graph.categoriesScreen()
            categories.await("the screen") { it.isLoaded }
            categories.send(CategoriesEvent.Create("Reading"))
            val shelf = categories.await("the shelf") { it.categories.size == 1 }.categories.single()
            assertEquals("Reading", shelf.name)
            assertEquals(0, shelf.titleCount)
            assertEquals(3, categories.state.uncategorizedCount)

            library.send(LibraryEvent.StartSelection(berserk))
            library.send(LibraryEvent.ToggleSelected(vagabond))
            library.await("two picked") { it.selection.keys == setOf(berserk, vagabond) }
            library.send(LibraryEvent.MoveSelectedToCategory)
            val asked = library.await("the request") { it.navRequest != null }
            val destination = asked.navRequest?.destination
            assertEquals(LibraryDestination.AssignCategories(listOf(Saved.berserk, Saved.vagabond)), destination)

            val sheet = graph.categoryAssign((destination as LibraryDestination.AssignCategories).series)
            sheet.await("the sheet") { it.isLoaded && it.rows.size == 1 }
            sheet.send(CategoryAssignEvent.Toggle(shelf.id))
            sheet.await("the tick") { it.rows.single().target == true }
            sheet.send(CategoryAssignEvent.Save)
            assertTrue(sheet.await("the sheet to finish") { it.done }.done)

            // The counts of the rail come from three queries that answer one after the other, so wait for all of them.
            val tabs = library.await("the rail with the filed shelf") { state -> state.tabs.map { it.titleCount } == listOf(3, 1, 2) }.tabs
            assertEquals(listOf("all", "uncategorized", shelf.id), tabs.map { it.id })
            assertEquals(listOf(3, 1, 2), tabs.map { it.titleCount })

            library.send(LibraryEvent.SelectTab(shelf.id))
            val onShelf = library.await("the shelf's titles") { it.selectedTabId == shelf.id && it.cards.size == 2 }
            assertEquals(listOf(berserk, vagabond), onShelf.keys)

            library.send(LibraryEvent.SelectTab("uncategorized"))
            assertEquals(
                listOf(monster),
                library.await("the unfiled title") { it.selectedTabId == "uncategorized" && it.cards.size == 1 }.keys,
            )

            library.send(LibraryEvent.SelectTab(LibraryUiState.ALL_TAB_ID))
            assertEquals(3, library.await("every title again") { it.selectedTabId == "all" && it.cards.size == 3 }.cards.size)
        }

    @Test
    fun `a tap on the sort key sorts ascending and a second tap reverses it and the choice is saved`() =
        flowTest { graph ->
            val library = graph.openWithThreeSaved()

            library.send(LibraryEvent.SetSort(LibrarySortKey.Title))
            val reversed = library.await("the title order to reverse") { it.keys.firstOrNull() == vagabond }
            assertEquals(listOf(vagabond, monster, berserk), reversed.keys)
            assertEquals(LibrarySort(LibrarySortKey.Title, descending = true), reversed.sort)

            library.send(LibraryEvent.SetSort(LibrarySortKey.DateAdded))
            val added = library.await("date added") { it.sort.key == LibrarySortKey.DateAdded && it.keys.size == 3 }
            assertEquals(listOf(berserk, vagabond, monster), added.keys)

            library.send(LibraryEvent.SetSort(LibrarySortKey.DateAdded))
            assertEquals(listOf(monster, vagabond, berserk), library.await("newest first") { it.keys.firstOrNull() == monster }.keys)

            eventually("the sort to be stored") {
                graph.libraryPreferences.settings
                    .first()
                    .sort ==
                    LibrarySort(LibrarySortKey.DateAdded, true)
            }
            val next = graph.libraryScreen()
            assertEquals(LibrarySort(LibrarySortKey.DateAdded, true), next.await("the saved sort") { it.cards.size == 3 }.sort)
        }

    @Test
    fun `the Unread chip leaves out a title the reader has started and the search matches the title ignoring case`() =
        flowTest { graph ->
            val library = graph.openWithThreeSaved()
            val page = graph.series(Saved.vagabond)
            page.awaitChapterList()
            page.send(SeriesEvent.SetChapterRead("c1", true))
            library.await("the started title") { state -> state.cards.single { it.key == vagabond }.readChapters == 1 }

            library.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.Unread))
            val unread = library.await("the unread titles") { it.narrowing.progress == LibraryProgressFilter.Unread && it.cards.size == 2 }
            assertEquals(listOf(berserk, monster), unread.keys)

            library.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.Started))
            assertEquals(
                listOf(vagabond),
                library
                    .await("the started chip") {
                        it.narrowing.progress == LibraryProgressFilter.Started &&
                            it.cards.size == 1
                    }.keys,
            )

            library.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.All))
            library.await("every title") { it.cards.size == 3 }
            library.send(LibraryEvent.Search("MON"))
            assertEquals(listOf(monster), library.await("the search") { it.narrowing.search == "MON" && it.cards.size == 1 }.keys)

            library.send(LibraryEvent.Search("nothing like it"))
            val none = library.await("no match") { it.cards.isEmpty() && it.emptyReason != null }
            assertEquals(LibraryEmptyReason.NoMatches, none.emptyReason)

            library.send(LibraryEvent.ClearFilters)
            assertNotNull(library.await("the filters to clear") { it.cards.size == 3 && !it.narrowing.isNarrowing }.cards.firstOrNull())
        }
}
