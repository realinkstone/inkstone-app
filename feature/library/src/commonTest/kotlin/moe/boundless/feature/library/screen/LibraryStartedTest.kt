package moe.boundless.feature.library.screen

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.core.model.library.LibrarySort
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryStartedTest {
    @Test
    fun `a stopped screen collects none of the store flows and reads nothing on a change`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()
            assertEquals(1, f.categories.summaryCollectors)
            assertEquals(1, f.categories.countCollectors)
            assertEquals(1, f.libraryStore.countCollectors)

            f.send(LibraryEvent.ScreenStopped)
            assertEquals(0, f.categories.summaryCollectors)
            assertEquals(0, f.categories.countCollectors)
            assertEquals(0, f.libraryStore.countCollectors)
            val reads = f.library.pageCalls

            f.library.setPinned(listOf(seriesOf("t001")), pinned = true)
            f.library.seed(entry("late"))
            f.library.setReadStats(seriesOf("t000"), readCount = 1, lastReadAtEpochMillis = 5)
            f.shelf("While stopped")
            f.settle()

            assertEquals(reads, f.library.pageCalls)
            assertEquals(3, f.state.cards.size)
        }

    @Test
    fun `ScreenStarted after a stop collects again and refreshes the list once`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()
            f.send(LibraryEvent.ScreenStopped)
            f.library.seed(entry("late", title = "Zulu"))
            f.settle()
            val reads = f.library.pageCalls

            f.send(LibraryEvent.ScreenStarted)

            assertEquals(reads + 1, f.library.pageCalls)
            assertEquals(4, f.state.cards.size)
            assertEquals(4, f.state.totalTitles)
            assertEquals(1, f.categories.summaryCollectors)
            assertEquals(1, f.libraryStore.countCollectors)
        }

    @Test
    fun `ScreenStarted while the screen is already started does nothing`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.settle()
            val reads = f.library.pageCalls

            f.send(LibraryEvent.ScreenStarted)
            f.send(LibraryEvent.ScreenStarted)

            assertEquals(reads, f.library.pageCalls)
        }

    @Test
    fun `a stop before the first read waits and the start begins the list`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(3)
            f.vm.onEvent(LibraryEvent.ScreenStopped)
            f.settle()

            assertEquals(0, f.library.pageCalls)

            f.send(LibraryEvent.ScreenStarted)
            assertEquals(3, f.state.cards.size)
        }

    @Test
    fun `a settings change while stopped waits for the start and then lists once under it`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a", title = "Alpha"), added = 1)
            f.library.seed(entry("b", title = "Bravo"), added = 2)
            f.settle()
            f.send(LibraryEvent.ScreenStopped)
            val reads = f.library.pageCalls

            f.preferences.update { it.copy(sort = LibrarySort(LibrarySortKey.DateAdded, descending = true)) }
            f.settle()
            assertEquals(reads, f.library.pageCalls)

            f.send(LibraryEvent.ScreenStarted)

            assertEquals(reads + 1, f.library.pageCalls)
            assertEquals(listOf("b", "a"), f.state.cards.map { it.series.mangaId })
        }

    @Test
    fun `a burst of ticks gives one leading refresh and one trailing refresh per half second`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(5)
            f.settle()
            val scheduler = dispatcher.scheduler
            val base = f.pages.calls.size
            val series = listOf(seriesOf("t001"))

            f.library.setPinned(series, pinned = true)
            f.runNow()
            assertEquals(base + 1, f.pages.calls.size, "the first change refreshes at once")

            for (i in 1..3) {
                scheduler.advanceTimeBy(100)
                f.library.setPinned(series, pinned = i % 2 == 0)
                f.runNow()
            }
            assertEquals(base + 1, f.pages.calls.size, "changes inside the window wait")

            scheduler.advanceTimeBy(199)
            scheduler.runCurrent()
            assertEquals(base + 1, f.pages.calls.size, "nothing before the window ends")

            scheduler.advanceTimeBy(1)
            scheduler.runCurrent()
            assertEquals(base + 2, f.pages.calls.size, "one trailing refresh at the end of the window")

            scheduler.advanceTimeBy(200)
            f.library.setPinned(series, pinned = true)
            f.runNow()
            assertEquals(base + 2, f.pages.calls.size, "a change in the next window waits")
            scheduler.advanceTimeBy(299)
            scheduler.runCurrent()
            assertEquals(base + 2, f.pages.calls.size, "nothing before the next window ends")
            scheduler.advanceTimeBy(1)
            scheduler.runCurrent()
            assertEquals(base + 3, f.pages.calls.size, "the next trailing refresh")

            // A quiet half second ends the cycle, so the next change is a leading one again.
            scheduler.advanceTimeBy(1000)
            f.library.setPinned(series, pinned = false)
            f.runNow()
            assertEquals(base + 4, f.pages.calls.size, "a quiet window makes the next change a leading one")
        }

    @Test
    fun `a refresh is one page call with the prefix size`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(200)
            f.settle()
            f.send(LibraryEvent.LoadMore)
            f.send(LibraryEvent.LoadMore)
            assertEquals(180, f.state.cards.size)
            val base = f.pages.calls.size

            f.library.setReadStats(seriesOf("t001"), readCount = 1, lastReadAtEpochMillis = 9)
            f.settle()

            assertEquals(base + 1, f.pages.calls.size)
            val refresh = f.pages.calls.last()
            assertEquals(180, refresh.limit)
            assertEquals(180, f.state.cards.size)
        }

    @Test
    fun `a pin refreshes the cards`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a", title = "Alpha"))
            f.library.seed(entry("b", title = "Bravo"))
            f.settle()
            val before = f.pages.calls.size

            f.library.setPinned(listOf(seriesOf("b")), pinned = true)
            f.settle()

            assertEquals(before + 1, f.pages.calls.size)
            assertEquals(listOf("b", "a"), f.state.cards.map { it.series.mangaId })
            assertTrue(
                f.state.cards
                    .first()
                    .pinned,
            )
        }

    @Test
    fun `a read mark refreshes the cards`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a", known = 10))
            f.settle()
            val before = f.pages.calls.size

            f.library.setReadStats(seriesOf("a"), readCount = 4, lastReadAtEpochMillis = 20)
            f.settle()

            assertEquals(before + 1, f.pages.calls.size)
            val card = f.state.cards.single()
            assertEquals(4, card.readChapters)
            assertEquals(6, card.unreadChapters)
        }

    @Test
    fun `new chapters from an update check refresh the cards`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("a", known = 10))
            f.settle()
            val before = f.pages.calls.size
            val seen = ChapterObservation(seriesOf("a"), count = 13, latestChapterAtEpochMillis = null, estimate = null)

            f.library.applyObservations(listOf(seen), checkedAtEpochMillis = 5)
            f.settle()

            assertEquals(before + 1, f.pages.calls.size)
            val card = f.state.cards.single()
            assertEquals(3, card.newChapters)
            assertEquals(13, card.knownChapters)
        }

    @Test
    fun `a shelf option refreshes the cards and the rail`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            val reading = f.shelf("Reading")
            f.library.seed(entry("a", categoryIds = setOf(reading.id)))
            f.settle()
            assertEquals(listOf("all", reading.id), f.state.tabs.map { it.id })
            val before = f.pages.calls.size

            f.library.setOptions(reading.id, CategoryOptions(true, CategorySortMode.Title, sortDescending = false, showInLibrary = false))
            f.settle()

            assertTrue(f.pages.calls.size > before)
            assertEquals(listOf("all"), f.state.tabs.map { it.id })
            assertEquals(1, f.state.cards.size)
        }

    @Test
    fun `the update progress is mirrored only while the screen is started`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.seedTitles(2)
            f.settle()
            val running = LibraryUpdateProgress(running = true, total = 10, done = 3)

            f.runner.setProgress(running)
            f.settle()
            assertEquals(running, f.state.update)

            f.send(LibraryEvent.ScreenStopped)
            f.runner.setProgress(LibraryUpdateProgress(running = true, total = 10, done = 7))
            f.settle()
            assertEquals(running, f.state.update)

            f.send(LibraryEvent.ScreenStarted)
            assertEquals(7, f.state.update.done)
        }
}
