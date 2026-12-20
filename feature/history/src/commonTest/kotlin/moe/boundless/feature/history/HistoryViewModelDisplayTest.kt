package moe.boundless.feature.history

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryLibraryScope
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.feature.history.grouping.HistoryFixture
import moe.boundless.feature.history.grouping.at
import moe.boundless.feature.history.grouping.hoursAgo
import moe.boundless.feature.history.grouping.rec
import moe.boundless.feature.history.grouping.runHistoryTest
import moe.boundless.feature.history.grouping.seriesOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** The ports of `history_display_test`: what the Display sheet and the Clear History sheet do to the list. */
class HistoryViewModelDisplayTest {
    private fun HistoryFixture.display() {
        read(
            rec("Bravo", at(2026, 6, 16, 12), timeReadMs = 4000),
            rec("Alpha", at(2026, 6, 17, 0, 0), timeReadMs = 6000),
        )
        settle()
    }

    @Test
    fun `date headers show by default and go away for a title order`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.display()
            assertEquals(listOf<RecencyBucket?>(RecencyBucket.Today, RecencyBucket.Yesterday), f.state.sections.map { it.bucket })

            f.send(HistoryEvent.SetSortOrder(HistorySortOrder.TitleAscending))
            assertEquals(listOf<RecencyBucket?>(null), f.state.sections.map { it.bucket })
            assertEquals(listOf("Alpha", "Bravo"), f.titles)

            f.send(HistoryEvent.SetSortOrder(HistorySortOrder.TitleDescending))
            assertEquals(listOf("Bravo", "Alpha"), f.titles)
        }

    @Test
    fun `Group by Date off drops the headers for Last Read`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.display()

            f.send(HistoryEvent.SetGroupByDate(false))

            assertEquals(listOf<RecencyBucket?>(null), f.state.sections.map { it.bucket })
            assertEquals(listOf("Alpha", "Bravo"), f.titles)
        }

    @Test
    fun `the sheet offers every order and each one is saved`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.display()

            for (order in HistorySortOrder.entries) {
                f.send(HistoryEvent.SetSortOrder(order))
                assertEquals(order, f.state.sortOrder)
                assertEquals(
                    order,
                    f.preferences.settings
                        .first()
                        .sortOrder,
                )
            }
        }

    @Test
    fun `a facet from the sheet narrows the list and leaves the history alone`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.display()
            f.save(seriesOf("Bravo"))
            f.settle()

            f.send(HistoryEvent.SetLibraryScope(HistoryLibraryScope.InLibrary))

            assertEquals(listOf("Bravo"), f.titles)
            assertEquals(true, f.state.filters.isNarrowing)
            assertEquals(
                2,
                f.fakeHistory.records
                    .first()
                    .size,
            )
        }

    @Test
    fun `a title the rules hide leaves the list only`() =
        runHistoryTest { dispatcher ->
            val hideMature = LibraryContentSettings(matureAction = ContentAction.Hide)
            val f = HistoryFixture(dispatcher, rules = ContentRules(signedIn = false), libraryActions = hideMature)
            f.read(rec("Alpha", at(2026, 6, 17, 0, 0), rating = ContentRating.Mature), rec("Bravo", at(2026, 6, 16, 12)))
            f.settle()

            assertEquals(listOf("Bravo"), f.titles)
            assertEquals(
                2,
                f.fakeHistory.records
                    .first()
                    .size,
            )
            assertNotNull(f.fakeHistory.anchorFor(seriesOf("Alpha")))
        }

    @Test
    fun `Clear History Today removes recent rows and Undo brings them back`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.display()

            f.send(HistoryEvent.Clear(HistoryClearRange.Today))
            assertEquals(listOf("Bravo"), f.titles)
            assertEquals(10000, f.fakeHistory.totalTimeReadMs.first())

            f.send(HistoryEvent.UndoRemoval(assertNotNull(f.state.undo).id))
            assertEquals(listOf("Alpha", "Bravo"), f.titles)
            assertEquals(10000, f.fakeHistory.totalTimeReadMs.first())
        }

    @Test
    fun `Clear History Everything and Undo restore the whole list`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.display()

            f.send(HistoryEvent.Clear(HistoryClearRange.Everything))
            assertEquals(emptyList(), f.titles)
            assertNull(f.state.message)

            f.send(HistoryEvent.UndoRemoval(assertNotNull(f.state.undo).id))
            assertEquals(
                2,
                f.fakeHistory.records
                    .first()
                    .size,
            )
            assertEquals(10000, f.fakeHistory.totalTimeReadMs.first())
        }

    @Test
    fun `Clear History Not in Library keeps saved titles`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.display()
            f.save(seriesOf("Alpha"))
            f.settle()

            f.send(HistoryEvent.Clear(HistoryClearRange.NotInLibrary))

            assertEquals(listOf("Alpha"), f.titles)
        }

    @Test
    fun `Undo after removing one title puts it back`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.display()

            f.send(HistoryEvent.RemoveTitle("toonily:Alpha"))
            assertEquals(listOf("Bravo"), f.titles)

            f.send(HistoryEvent.UndoRemoval(assertNotNull(f.state.undo).id))
            assertEquals(2, f.rows.size)
        }

    @Test
    fun `the last two hours and today use the right cutoffs`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            val now = at(2026, 9, 30, 15, 30)
            f.clock.set(now)
            f.read(
                rec("Recent", now - 90.minutes),
                rec("Earlier today", now - 5.hours),
                rec("Yesterday", now - 20.hours),
            )
            f.settle()

            f.send(HistoryEvent.Clear(HistoryClearRange.Last2Hours))
            assertEquals(listOf("Earlier today", "Yesterday"), f.titles)
            assertEquals(1, f.state.undo?.removedRows)

            f.send(HistoryEvent.Clear(HistoryClearRange.Today))
            assertEquals(listOf("Yesterday"), f.titles)
        }

    @Test
    fun `the old row for a title stays with the title when a new chapter is read`() =
        runHistoryTest { dispatcher ->
            val f = HistoryFixture(dispatcher)
            f.read(rec("Solo", hoursAgo(5), number = 3.0))
            f.settle()
            val key = f.rows.single().key
            f.send(HistoryEvent.ToggleExpanded(key))

            f.read(rec("Solo", hoursAgo(1), number = 4.0))
            f.settle()

            assertEquals(key, f.rows.single().key)
            assertEquals(true, f.rows.single().expanded)
        }
}
