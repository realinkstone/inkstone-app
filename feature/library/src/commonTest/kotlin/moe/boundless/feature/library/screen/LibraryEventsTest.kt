package moe.boundless.feature.library.screen

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.library.LibrarySort
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.LibrarySourceOption
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.library.LibraryDestination
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryNarrowing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class LibraryEventsTest {
    private fun LibraryFixture.ids(): List<String> = state.cards.map { it.series.mangaId }

    @Test
    fun `SetSort starts a new key ascending and reverses the key in force and saves it`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a", title = "Alpha"), added = 3)
            f.library.seed(entry("b", title = "Bravo"), added = 2)
            f.library.seed(entry("c", title = "Charlie"), added = 1)
            f.settle()
            assertEquals(listOf("a", "b", "c"), f.ids())

            f.send(LibraryEvent.SetSort(LibrarySortKey.DateAdded))
            assertEquals(LibrarySort(LibrarySortKey.DateAdded, descending = false), f.state.sort)
            assertEquals(listOf("c", "b", "a"), f.ids())
            assertEquals(
                LibrarySort(LibrarySortKey.DateAdded, descending = false),
                f.preferences.settings
                    .first()
                    .sort,
            )

            f.send(LibraryEvent.SetSort(LibrarySortKey.DateAdded))
            assertEquals(LibrarySort(LibrarySortKey.DateAdded, descending = true), f.state.sort)
            assertEquals(listOf("a", "b", "c"), f.ids())
            assertEquals(
                true,
                f.preferences.settings
                    .first()
                    .sort.descending,
            )

            f.send(LibraryEvent.SetSort(LibrarySortKey.DateAdded))
            assertEquals(false, f.state.sort.descending)

            f.send(LibraryEvent.SetSort(LibrarySortKey.DateAdded))
            f.send(LibraryEvent.SetSort(LibrarySortKey.Title))
            assertEquals(LibrarySort(LibrarySortKey.Title, descending = false), f.state.sort)
        }

    @Test
    fun `random has no direction so choosing it again changes nothing`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(8)
            f.settle()

            f.send(LibraryEvent.SetSort(LibrarySortKey.Random))
            val shuffled = f.keys
            val calls = f.pages.calls.size
            f.send(LibraryEvent.SetSort(LibrarySortKey.Random))

            assertEquals(LibrarySort(LibrarySortKey.Random, descending = false), f.state.sort)
            assertEquals(calls, f.pages.calls.size)
            assertEquals(shuffled, f.keys)
            assertEquals(
                LibrarySort(LibrarySortKey.Random),
                f.preferences.settings
                    .first()
                    .sort,
            )
        }

    @Test
    fun `the shuffle seed is drawn once so a refresh keeps the order`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, settings = LibrarySettings(sort = LibrarySort(LibrarySortKey.Random)))
            f.seedTitles(30)
            f.settle()
            val first = f.keys

            f.library.setReadStats(seriesOf("t003"), readCount = 1)
            f.settle()

            assertEquals(first, f.keys)
            assertEquals(first.toSet().size, first.size)
        }

    @Test
    fun `the Type filter is saved and the other narrowing lasts for the visit`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("comic", title = "Comic", medium = SourceMedium.Comics, status = "Ongoing"))
            f.library.seed(entry("novel", title = "Novel", medium = SourceMedium.Novel, status = "Completed"))
            f.settle()

            f.send(LibraryEvent.SetContentType(LibraryContentType.Novels))
            assertEquals(listOf("novel"), f.ids())
            assertEquals(LibraryContentType.Novels, f.state.narrowing.contentType)
            assertEquals(
                LibraryContentType.Novels,
                f.preferences.settings
                    .first()
                    .contentType,
            )

            f.send(LibraryEvent.SetContentType(LibraryContentType.All))
            f.send(LibraryEvent.Search("com"))
            f.send(LibraryEvent.ToggleStatus(MangaStatus.Ongoing))
            f.send(LibraryEvent.ToggleSource(SRC))
            f.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.Unread))
            assertEquals(LibrarySettings(), f.preferences.settings.first())

            val visit = LibraryFixture(dispatcher, settings = LibrarySettings(contentType = LibraryContentType.Novels))
            visit.library.seed(entry("novel", medium = SourceMedium.Novel))
            visit.settle()
            assertEquals(LibraryContentType.Novels, visit.state.narrowing.contentType)
            assertEquals(LibraryProgressFilter.All, visit.state.narrowing.progress)
            assertTrue(
                visit.state.narrowing.search
                    .isEmpty(),
            )
        }

    @Test
    fun `a search narrows by title ignoring case and echoes what it was given`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a", title = "Solo Leveling"))
            f.library.seed(entry("b", title = "Another Solo"))
            f.library.seed(entry("c", title = "Berserk"))
            f.settle()

            f.send(LibraryEvent.Search("  SOLO "))

            assertEquals(listOf("b", "a"), f.ids())
            assertEquals("  SOLO ", f.state.narrowing.search)
            assertTrue(f.state.narrowing.isNarrowing)
        }

    @Test
    fun `a search that only adds spaces asks nothing and a blank search is not narrowing`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.send(LibraryEvent.Search("t00"))
            val calls = f.pages.calls.size

            f.send(LibraryEvent.Search("t00 "))
            assertEquals(calls, f.pages.calls.size)

            f.send(LibraryEvent.Search("   "))
            assertEquals(calls + 1, f.pages.calls.size)
            assertEquals(false, f.state.narrowing.isNarrowing)
            assertEquals(3, f.state.cards.size)
        }

    @Test
    fun `source and status facets combine with each other and with the progress chip`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, sources = listOf(testInstalled(SRC), testInstalled("other")))
            f.library.seed(entry("a", title = "Alpha", status = "Ongoing", known = 5))
            f.library.seed(entry("b", title = "Bravo", status = "Completed", known = 5))
            f.library.seed(entry("c", title = "Charlie", status = "Ongoing", source = "other", known = 5))
            f.library.seed(entry("d", title = "Delta", status = "Ongoing", known = 5))
            f.library.setReadStats(seriesOf("d"), readCount = 2)
            f.settle()

            f.send(LibraryEvent.ToggleStatus(MangaStatus.Ongoing))
            assertEquals(listOf("a", "c", "d"), f.ids())

            f.send(LibraryEvent.ToggleSource("other"))
            assertEquals(listOf("c"), f.ids())

            f.send(LibraryEvent.ToggleSource("other"))
            f.send(LibraryEvent.ToggleSource(SRC))
            f.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.Started))
            assertEquals(listOf("d"), f.ids())
            assertEquals(setOf(SRC), f.state.narrowing.sourceIds)
            assertEquals(setOf(MangaStatus.Ongoing), f.state.narrowing.statuses)
            assertTrue(f.state.narrowing.facetsActive)

            f.send(LibraryEvent.ToggleStatus(MangaStatus.Ongoing))
            f.send(LibraryEvent.ToggleSource(SRC))
            f.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.All))
            assertEquals(4, f.state.cards.size)
        }

    @Test
    fun `the progress chips read the read counts`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("none", title = "A none", known = 5))
            f.library.seed(entry("some", title = "B some", known = 5))
            f.library.seed(entry("all", title = "C all", known = 5))
            f.library.setReadStats(seriesOf("some"), readCount = 2)
            f.library.setReadStats(seriesOf("all"), readCount = 5)
            f.settle()

            f.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.Unread))
            assertEquals(listOf("none"), f.ids())
            f.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.Started))
            assertEquals(listOf("some"), f.ids())
            f.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.Completed))
            assertEquals(listOf("all"), f.ids())
        }

    @Test
    fun `ClearFilters clears the chip the facets the search and the Type filter`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, settings = LibrarySettings(contentType = LibraryContentType.Novels))
            f.library.seed(entry("a", title = "Alpha", status = "Ongoing", medium = SourceMedium.Comics))
            f.settle()
            assertTrue(f.state.cards.isEmpty())
            assertTrue(f.state.narrowing.isNarrowing)

            f.send(LibraryEvent.Search("alpha"))
            f.send(LibraryEvent.ToggleStatus(MangaStatus.Ongoing))
            f.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.Unread))
            f.send(LibraryEvent.ClearFilters)

            assertEquals(listOf("a"), f.ids())
            assertEquals(LibraryNarrowing(), f.state.narrowing)
            val saved = f.preferences.settings.first()
            assertEquals(LibraryContentType.All, saved.contentType)
        }

    @Test
    fun `the look events change the look and are saved`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(2)
            f.settle()
            val calls = f.pages.calls.size
            val badges = LibraryBadges(newChapters = false, downloadedCount = false)

            f.send(LibraryEvent.SetDisplayMode(LibraryDisplayMode.DetailedList))
            f.send(LibraryEvent.SetDensity(LibraryGridDensity.Large))
            f.send(LibraryEvent.SetBadges(badges))
            f.send(LibraryEvent.SetProgressReadout(LibraryProgressReadout.PercentRead))

            val look = f.state.look
            assertEquals(LibraryDisplayMode.DetailedList, look.displayMode)
            assertEquals(LibraryGridDensity.Large, look.density)
            assertEquals(badges, look.badges)
            assertEquals(LibraryProgressReadout.PercentRead, look.progressReadout)
            val saved = f.preferences.settings.first()
            assertEquals(LibraryDisplayMode.DetailedList, saved.displayMode)
            assertEquals(LibraryGridDensity.Large, saved.density)
            assertEquals(badges, saved.badges)
            assertEquals(LibraryProgressReadout.PercentRead, saved.progressReadout)
            assertEquals(calls, f.pages.calls.size)
        }

    @Test
    fun `turning the filter chips off puts a picked chip away`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a", title = "Alpha", known = 5))
            f.library.seed(entry("b", title = "Bravo", known = 5))
            f.library.setReadStats(seriesOf("a"), readCount = 5)
            f.settle()
            f.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.Completed))
            assertEquals(listOf("a"), f.ids())

            f.preferences.update { it.copy(showFilterChips = false) }
            f.settle()

            assertEquals(false, f.state.look.showFilterChips)
            assertEquals(LibraryProgressFilter.All, f.state.narrowing.progress)
            assertEquals(listOf("a", "b"), f.ids())

            f.preferences.update { it.copy(showFilterChips = true) }
            f.settle()
            assertEquals(listOf("a", "b"), f.ids())
        }

    @Test
    fun `source pills list each source once with its title count`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a"))
            f.library.seed(entry("b"))
            f.library.seed(entry("c", source = "other"))
            f.settle()

            assertEquals(listOf(SRC to 2, "other" to 1), f.state.sourcePills.map { it.sourceId to it.titleCount })

            f.pages.sourceOptionsOverride =
                listOf(
                    LibrarySourceOption("one", "One", 3),
                    LibrarySourceOption("one", "One again", 2),
                    LibrarySourceOption("two", "Two", 1),
                )
            f.library.seed(entry("d"))
            f.settle()

            assertEquals(listOf("one", "two"), f.state.sourcePills.map { it.sourceId })
            assertEquals(
                "One",
                f.state.sourcePills
                    .first()
                    .label,
            )
            assertEquals(
                3,
                f.state.sourcePills
                    .first()
                    .titleCount,
            )
        }

    @Test
    fun `OpenTitle asks for the series page and NavHandled clears only its own request`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(2)
            f.settle()

            f.send(LibraryEvent.OpenTitle("ext:t001"))
            val first = f.state.navRequest
            assertEquals(LibraryDestination.OpenSeries(seriesOf("t001")), first?.destination)

            f.send(LibraryEvent.NavHandled((first?.id ?: 0) + 100))
            assertEquals(first, f.state.navRequest)

            f.send(LibraryEvent.NavHandled(first?.id ?: 0))
            assertNull(f.state.navRequest)

            f.send(LibraryEvent.OpenTitle("ext:t000"))
            assertTrue((f.state.navRequest?.id ?: 0) > (first?.id ?: 0))
        }

    @Test
    fun `OpenTitle ignores an unknown key and a blurred cover`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, rules = ContentRules(ContentSettings(unrestrictedUnlocked = true), signedIn = true))
            f.library.seed(entry("blurred", rating = ContentRating.Mature))
            f.settle()

            f.send(LibraryEvent.OpenTitle("ext:blurred"))
            f.send(LibraryEvent.OpenTitle("ext:missing"))
            assertNull(f.state.navRequest)

            f.send(LibraryEvent.RevealCover("ext:blurred"))
            f.send(LibraryEvent.OpenTitle("ext:blurred"))
            assertIs<LibraryDestination.OpenSeries>(f.state.navRequest?.destination)
        }

    @Test
    fun `the menu events ask for the categories and the update settings`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.settle()

            f.send(LibraryEvent.OpenCategories)
            assertEquals(LibraryDestination.ManageCategories, f.state.navRequest?.destination)
            f.send(LibraryEvent.OpenUpdateSettings)
            assertEquals(LibraryDestination.OpenUpdateSettings, f.state.navRequest?.destination)
            f.send(LibraryEvent.FindMissingSources)
            assertEquals(LibraryDestination.FindMissingSources, f.state.navRequest?.destination)
            f.send(LibraryEvent.OpenMergeDuplicates)
            assertEquals(LibraryDestination.MergeDuplicates, f.state.navRequest?.destination)
        }

    @Test
    fun `Retry with nothing failed does nothing`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(2)
            f.settle()
            val calls = f.pages.calls.size

            f.send(LibraryEvent.Retry)

            assertEquals(calls, f.pages.calls.size)
        }

    @Test
    fun `the shuffle seed comes from the clock so the same moment gives the same order`() =
        runScreenTest { dispatcher ->
            val random = LibrarySettings(sort = LibrarySort(LibrarySortKey.Random))
            val first = LibraryFixture(dispatcher, settings = random)
            val same = LibraryFixture(dispatcher, settings = random)
            val later = LibraryFixture(dispatcher, settings = random)
            later.clock.advance(1.seconds)
            for (f in listOf(first, same, later)) f.seedTitles(40)

            first.settle()
            same.settle()
            later.settle()

            assertEquals(first.keys, same.keys)
            assertTrue(first.keys != later.keys)
        }
}
