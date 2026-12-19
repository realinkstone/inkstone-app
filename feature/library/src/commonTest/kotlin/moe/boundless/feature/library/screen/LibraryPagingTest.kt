package moe.boundless.feature.library.screen

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryPage
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.feature.library.LibraryEmptyReason
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryPhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryPagingTest {
    private val hideUnknown = LibraryContentSettings(unknownAction = ContentAction.Hide)

    @Test
    fun `the first page holds sixty titles and says more exist`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(130)
            f.settle()

            assertEquals(LibraryPhase.Ready, f.state.phase)
            assertEquals(60, f.state.cards.size)
            assertTrue(f.state.paging.hasMore)
            assertFalse(f.state.paging.isLoadingMore)
            assertNull(f.state.emptyReason)
            assertNull(f.state.error)
            assertEquals(1, f.pages.calls.size)
            assertEquals(
                60,
                f.pages.calls
                    .single()
                    .limit,
            )
            assertNull(
                f.pages.calls
                    .single()
                    .after,
            )
            assertEquals("ext:t000", f.keys.first())
        }

    @Test
    fun `LoadMore follows the cursor chain and stops at the end`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(130)
            f.settle()

            f.send(LibraryEvent.LoadMore)
            assertEquals(120, f.state.cards.size)
            assertTrue(f.state.paging.hasMore)
            assertEquals(f.keys.distinct(), f.keys)

            f.send(LibraryEvent.LoadMore)
            assertEquals(130, f.state.cards.size)
            assertFalse(f.state.paging.hasMore)
            assertEquals((0 until 130).map { "ext:t" + it.toString().padStart(3, '0') }, f.keys)

            val calls = f.pages.calls.size
            f.send(LibraryEvent.LoadMore)
            assertEquals(calls, f.pages.calls.size)
        }

    @Test
    fun `LoadMore is ignored while a page is in flight`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(130)
            f.settle()
            val gate = CompletableDeferred<Unit>()
            f.pages.hold = gate

            f.vm.onEvent(LibraryEvent.LoadMore)
            f.settle()
            assertTrue(f.state.paging.isLoadingMore)
            f.vm.onEvent(LibraryEvent.LoadMore)
            f.settle()
            assertEquals(2, f.pages.calls.size)

            gate.complete(Unit)
            f.settle()
            assertFalse(f.state.paging.isLoadingMore)
            assertEquals(120, f.state.cards.size)
        }

    @Test
    fun `a change refreshes the loaded prefix in one call and keeps the scroll length`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(130)
            f.settle()
            f.send(LibraryEvent.LoadMore)
            assertEquals(120, f.state.cards.size)
            val before = f.pages.calls.size

            f.library.setReadStats(seriesOf("t003"), readCount = 4, lastReadAtEpochMillis = 50)
            f.settle()

            assertEquals(before + 1, f.pages.calls.size)
            val refresh = f.pages.calls.last()
            assertNull(refresh.after)
            assertEquals(120, refresh.limit)
            assertEquals(120, f.state.cards.size)
            assertEquals(
                4,
                f.state.cards
                    .first { it.series.mangaId == "t003" }
                    .readChapters,
            )
        }

    @Test
    fun `a pin lifts the title to the head and the refresh keeps the unpinned length`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(130)
            f.settle()
            f.send(LibraryEvent.LoadMore)

            f.library.setPinned(listOf(seriesOf("t005")), pinned = true)
            f.settle()

            assertEquals("ext:t005", f.keys.first())
            assertTrue(
                f.state.cards
                    .first()
                    .pinned,
            )
            assertEquals(121, f.state.cards.size)
            assertEquals(
                120,
                f.pages.calls
                    .last()
                    .limit,
            )
        }

    @Test
    fun `a refresh of a short library still asks for a whole page`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()

            f.library.seed(entry("late", title = "Zulu"))
            f.settle()

            assertEquals(
                60,
                f.pages.calls
                    .last()
                    .limit,
            )
            assertEquals(4, f.state.cards.size)
        }

    @Test
    fun `a stale answer of an older generation is dropped`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a1", title = "Alpha one"))
            f.library.seed(entry("a2", title = "Alpha two"))
            f.library.seed(entry("b1", title = "Beta one"))
            f.settle()
            val gate = CompletableDeferred<Unit>()
            f.pages.hold = gate

            f.vm.onEvent(LibraryEvent.Search("alpha"))
            f.settle()
            f.vm.onEvent(LibraryEvent.Search("beta"))
            f.settle()
            assertEquals(listOf("b1"), f.state.cards.map { it.series.mangaId })

            gate.complete(Unit)
            f.settle()

            assertEquals(listOf("b1"), f.state.cards.map { it.series.mangaId })
            assertFalse(f.state.paging.isLoadingMore)
        }

    @Test
    fun `a short page is asked again at most four times in a row while cards has something`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, scanLimit = 3, libraryActions = hideUnknown)
            f.library.seed(entry("a00", title = "A visible"))
            for (i in 0 until 40) f.library.seed(entry("z$i", title = "Z hidden $i", rating = ContentRating.Unknown))
            f.settle()

            assertEquals(listOf("a00"), f.state.cards.map { it.series.mangaId })
            assertEquals(1 + MAX_REASKS, f.pages.calls.size)
            assertTrue(f.state.paging.hasMore)
            assertNull(f.state.emptyReason)

            f.settle()
            assertEquals(1 + MAX_REASKS, f.pages.calls.size)

            f.send(LibraryEvent.LoadMore)
            assertEquals(2 * (1 + MAX_REASKS), f.pages.calls.size)
        }

    @Test
    fun `an empty list keeps asking and stays loading until a last page is read`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, scanLimit = 3, libraryActions = hideUnknown)
            for (i in 0 until 10) f.library.seed(entry("z$i", title = "Z hidden $i", rating = ContentRating.Unknown))
            val gate = CompletableDeferred<Unit>()
            f.pages.beforeCall = { number -> if (number == 3) gate.await() }
            f.settle()

            assertEquals(LibraryPhase.Loading, f.state.phase)
            assertTrue(f.state.cards.isEmpty())
            assertNull(f.state.emptyReason)
            assertNull(f.state.error)
            assertEquals(3, f.pages.calls.size)

            gate.complete(Unit)
            f.settle()

            assertEquals(4, f.pages.calls.size)
            assertEquals(LibraryPhase.Ready, f.state.phase)
            assertEquals(LibraryEmptyReason.AllHidden, f.state.emptyReason)
            assertEquals(10, f.state.totalTitles)
        }

    @Test
    fun `after the first load a restart stays loading while it asks past hidden titles`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, scanLimit = 3, libraryActions = hideUnknown)
            f.library.seed(entry("a1", title = "Alpha"))
            for (i in 0 until 10) f.library.seed(entry("z$i", title = "Zulu $i", rating = ContentRating.Unknown))
            f.settle()
            assertEquals(listOf("a1"), f.state.cards.map { it.series.mangaId })
            val gate = CompletableDeferred<Unit>()
            val seen = f.pages.calls.size
            f.pages.beforeCall = { number -> if (number == seen + 3) gate.await() }

            f.vm.onEvent(LibraryEvent.Search("zulu"))
            f.settle()

            assertEquals(LibraryPhase.Ready, f.state.phase)
            assertTrue(f.state.paging.isLoadingMore)
            assertTrue(f.state.cards.isEmpty())
            assertNull(f.state.emptyReason)

            gate.complete(Unit)
            f.settle()

            assertFalse(f.state.paging.isLoadingMore)
            assertEquals(LibraryEmptyReason.NoMatches, f.state.emptyReason)
        }

    @Test
    fun `a cursor that does not advance ends the loop`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(5)
            val stuck = LibraryCursor(position = 1)
            f.pages.rewrite = { _, _ -> Outcome.Success(LibraryPage(emptyList(), stuck)) }
            f.settle()

            assertEquals(2, f.pages.calls.size)
            assertEquals(LibraryPhase.Ready, f.state.phase)
            assertTrue(f.state.cards.isEmpty())
            assertFalse(f.state.paging.hasMore)
            assertEquals(LibraryEmptyReason.AllHidden, f.state.emptyReason)
        }

    @Test
    fun `a refresh whose page is empty with a cursor keeps asking the same way`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, scanLimit = 3)
            for (i in 0 until 10) f.library.seed(entry("u$i", title = "Unknown $i", rating = ContentRating.Unknown))
            f.settle()
            assertEquals(10, f.state.cards.size)
            val before = f.pages.calls.size

            f.libraryContent.setAction(ContentRating.Unknown, ContentAction.Hide)
            f.settle()

            assertEquals(4, f.pages.calls.size - before)
            assertTrue(f.state.cards.isEmpty())
            assertEquals(LibraryEmptyReason.AllHidden, f.state.emptyReason)
        }

    @Test
    fun `the Downloaded and Tracked chips with no marks give NoMatches after one page call`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(5)
            f.settle()

            for (chip in listOf(LibraryProgressFilter.Downloaded, LibraryProgressFilter.Tracked)) {
                val before = f.pages.calls.size
                f.send(LibraryEvent.SetProgressFilter(chip))

                assertEquals(1, f.pages.calls.size - before, chip.name)
                assertTrue(f.state.cards.isEmpty())
                assertEquals(LibraryEmptyReason.NoMatches, f.state.emptyReason)
                f.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.All))
                assertEquals(5, f.state.cards.size)
            }
        }

    @Test
    fun `the first page failing with nothing kept is an error that Retry clears`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.library.failWith = AppError.Storage("The library could not be read.")
            f.settle()

            assertEquals(LibraryPhase.Failed, f.state.phase)
            assertEquals("The library could not be read.", f.state.error?.message)
            assertEquals(ErrorKind.Storage, f.state.error?.kind)
            assertTrue(f.state.cards.isEmpty())
            assertNull(f.state.emptyReason)

            f.library.failWith = null
            f.send(LibraryEvent.Retry)

            assertEquals(LibraryPhase.Ready, f.state.phase)
            assertNull(f.state.error)
            assertEquals(3, f.state.cards.size)
        }

    @Test
    fun `a later page failing keeps the cards and LoadMore asks again`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(130)
            f.settle()
            f.library.failWith = AppError.Network("Offline")

            f.send(LibraryEvent.LoadMore)

            assertEquals(60, f.state.cards.size)
            assertEquals(
                "Offline",
                f.state.paging.error
                    ?.message,
            )
            assertFalse(f.state.paging.isLoadingMore)
            assertNull(f.state.error)
            assertEquals(LibraryPhase.Ready, f.state.phase)

            f.library.failWith = null
            f.send(LibraryEvent.Retry)

            assertEquals(120, f.state.cards.size)
            assertNull(f.state.paging.error)
        }

    @Test
    fun `a refresh that fails keeps the cards and shows the footer error`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()

            f.library.setPinned(listOf(seriesOf("t001")), pinned = true)
            f.library.failWith = AppError.Storage("Busy")
            f.settle()

            assertEquals(3, f.state.cards.size)
            assertEquals(
                "Busy",
                f.state.paging.error
                    ?.message,
            )
            assertNull(f.state.error)

            f.library.failWith = null
            f.send(LibraryEvent.Retry)
            assertNull(f.state.paging.error)
            assertTrue(
                f.state.cards
                    .first()
                    .pinned,
            )
        }

    @Test
    fun `a title that moves across a page boundary is listed once`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(130)
            f.settle()
            val repeated =
                f.state.cards
                    .first()
                    .series
            f.pages.rewrite = { number, real ->
                if (number == 2 && real is Outcome.Success) {
                    val row = (f.library.rows(listOf(repeated)) as Outcome.Success).value.single()
                    Outcome.Success(real.value.copy(rows = listOf(row) + real.value.rows))
                } else {
                    real
                }
            }

            f.send(LibraryEvent.LoadMore)

            assertEquals(120, f.state.cards.size)
            assertEquals(f.keys.distinct(), f.keys)
        }

    @Test
    fun `nothing saved is NoTitles`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.settle()

            assertEquals(LibraryEmptyReason.NoTitles, f.state.emptyReason)
            assertEquals(LibraryPhase.Ready, f.state.phase)
            assertEquals(0, f.state.totalTitles)
        }

    @Test
    fun `a shelf with nothing on it is TabEmpty even with a filter on`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            val empty = f.shelf("Empty")
            f.library.seed(entry("a"))
            f.send(LibraryEvent.SelectTab(empty.id))

            assertEquals(LibraryEmptyReason.TabEmpty, f.state.emptyReason)

            f.send(LibraryEvent.Search("anything"))
            assertEquals(LibraryEmptyReason.TabEmpty, f.state.emptyReason)
        }

    @Test
    fun `a search that matches nothing is NoMatches and a hidden library is AllHidden`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, libraryActions = hideUnknown)
            f.library.seed(entry("a", rating = ContentRating.Unknown))
            f.settle()
            assertEquals(LibraryEmptyReason.AllHidden, f.state.emptyReason)

            f.send(LibraryEvent.Search("zzz"))
            assertEquals(LibraryEmptyReason.NoMatches, f.state.emptyReason)

            f.send(LibraryEvent.ClearFilters)
            assertEquals(LibraryEmptyReason.AllHidden, f.state.emptyReason)
        }

    @Test
    fun `the first page is traced as the screen load and later pages as library pages`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(130)
            f.settle()

            assertEquals(listOf("screen.library.load"), f.tracer.begun)
            assertTrue("end screen.library.load" in f.tracer.events)

            f.send(LibraryEvent.LoadMore)
            f.library.setReadStats(seriesOf("t001"), readCount = 1)
            f.settle()

            assertEquals(listOf("screen.library.load", "screen.library.page", "screen.library.page"), f.tracer.begun)
        }

    @Test
    fun `a holder cleared before its first state ends the load span`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.vm
            f.clear()

            assertTrue("end screen.library.load" in f.tracer.events)
        }

    @Test
    fun `the page work runs on the default lane`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()

            assertTrue(f.defaultLane.dispatched > 0)
            assertNotNull(f.state.cards.firstOrNull())
        }

    @Test
    fun `a shelf option of the selected shelf reorders its cards`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            val reading = f.shelf("Reading")
            f.library.seed(entry("a", title = "Alpha", categoryIds = setOf(reading.id)))
            f.library.seed(entry("b", title = "Bravo", categoryIds = setOf(reading.id)))
            f.send(LibraryEvent.SelectTab(reading.id))
            assertEquals(listOf("a", "b"), f.state.cards.map { it.series.mangaId })

            f.library.setOptions(reading.id, CategoryOptions(true, CategorySortMode.Title, sortDescending = true, showInLibrary = true))
            f.settle()

            assertEquals(listOf("b", "a"), f.state.cards.map { it.series.mangaId })
        }

    @Test
    fun `a change while the first page is in flight asks the first page again so it sees the write`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a", title = "Alpha"))
            val gate = CompletableDeferred<Unit>()
            f.pages.hold = gate
            f.vm
            f.settle()
            assertEquals(LibraryPhase.Loading, f.state.phase)

            f.library.seed(entry("b", title = "Bravo"))
            f.settle()
            gate.complete(Unit)
            f.settle()

            assertEquals(LibraryPhase.Ready, f.state.phase)
            assertEquals(listOf("a", "b"), f.state.cards.map { it.series.mangaId })
            assertEquals(2, f.pages.calls.size)
        }

    @Test
    fun `a refresh replaces a LoadMore in flight and the late page is dropped`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(130)
            f.settle()
            val gate = CompletableDeferred<Unit>()
            f.pages.hold = gate
            f.vm.onEvent(LibraryEvent.LoadMore)
            f.settle()
            assertTrue(f.state.paging.isLoadingMore)

            f.library.setReadStats(seriesOf("t001"), readCount = 1, lastReadAtEpochMillis = 3)
            f.settle()
            assertFalse(f.state.paging.isLoadingMore)
            assertEquals(60, f.state.cards.size)

            gate.complete(Unit)
            f.settle()

            assertEquals(60, f.state.cards.size)
            assertEquals(f.keys.distinct(), f.keys)
            assertTrue(f.state.paging.hasMore)
        }
}
