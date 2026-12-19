package moe.boundless.integration

import kotlinx.coroutines.delay
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.libraryKey
import moe.boundless.feature.history.HistoryEvent
import moe.boundless.feature.history.HistoryRow
import moe.boundless.feature.history.HistoryUiState
import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * What a reader's write does to a screen that is open, and to one that is not: a Library or History that is started follows
 * the database, one that is stopped reads nothing, and the start after a stop reads once.
 */
class LiveRefreshFlowTest {
    private val HistoryUiState.rows: List<HistoryRow> get() = sections.flatMap { it.rows }

    private val first = SeriesRef("ext", "m0001")
    private val second = SeriesRef("ext", "m0002")
    private val third = SeriesRef("ext", "m0003")

    private fun RealGraph.pageLoads(): Int = spans.begun.count { it == "screen.library.page" }

    @Test
    fun `a write of the reader moves the card of an open Library and the order under the last read sort`() =
        flowTest { graph ->
            graph.saveTitles(3, known = 10)
            val library = graph.libraryScreen()
            library.await("the three cards") { it.cards.size == 3 }
            library.send(LibraryEvent.SetSort(LibrarySortKey.LastRead))
            library.send(LibraryEvent.SetSort(LibrarySortKey.LastRead))
            library.await("the newest read first") { it.sort.key == LibrarySortKey.LastRead && it.sort.descending && it.cards.size == 3 }

            graph.recorder.record(session(second, "c1", 1.0, progressFraction = 0.5)).ok()

            val moved = library.await("the card to move") { state -> state.cards.firstOrNull()?.key == libraryKey(second) }
            assertEquals(50, moved.cards.first().progressPermille)
            assertEquals(listOf(libraryKey(second)), moved.continueReading.map { it.key })
            val row =
                graph.pages
                    .rows(listOf(second))
                    .ok()
                    .single()
            assertTrue(row.lastReadAtEpochMillis > 0L)
            assertEquals(50, row.progressPermille)
        }

    @Test
    fun `a Library that is stopped reads nothing and the start after it reads once`() =
        flowTest { graph ->
            graph.saveTitles(3, known = 10)
            val library = graph.libraryScreen()
            library.await("the three cards") { it.cards.size == 3 }
            graph.recorder.record(session(first, "c1", 1.0, progressFraction = 0.5)).ok()
            library.await("the open library to follow") { state -> state.cards.first { it.series == first }.progressPermille == 50 }

            library.send(LibraryEvent.ScreenStopped)
            delay(200.milliseconds)
            val loadsWhenStopped = graph.pageLoads()
            graph.recorder.record(session(first, "c1", 1.0, progressFraction = 0.8)).ok()
            graph.library
                .add(
                    moe.boundless.data.testing
                        .testNewEntry(mangaId = "m0004", title = "Title 0004", known = 10),
                ).ok()
            delay(1.seconds)

            assertEquals(
                50,
                library.state.cards
                    .first { it.series == first }
                    .progressPermille,
            )
            assertEquals(3, library.state.cards.size)
            assertEquals(3, library.state.totalTitles)
            assertEquals(loadsWhenStopped, graph.pageLoads())

            library.send(LibraryEvent.ScreenStarted)

            val fresh = library.await("the list to read again") { state -> state.cards.size == 4 && state.totalTitles == 4 }
            assertEquals(80, fresh.cards.first { it.series == first }.progressPermille)
            delay(1.seconds)
            assertEquals(loadsWhenStopped + 1, graph.pageLoads())
        }

    @Test
    fun `a burst of writes gives an open Library one refresh at the start of the window and one at its end`() =
        flowTest { graph ->
            graph.saveTitles(3, known = 10)
            val library = graph.libraryScreen()
            library.await("the three cards") { it.cards.size == 3 }
            delay(700.milliseconds)
            val before = graph.pageLoads()

            repeat(20) { step ->
                graph.recorder.record(session(third, "c1", 1.0, progressFraction = (step + 1) / 20.0)).ok()
            }
            library.await("the last write") { state -> state.cards.first { it.series == third }.progressPermille == 100 }
            delay(1.seconds)

            val refreshes = graph.pageLoads() - before
            assertTrue(refreshes in 1..3, "a burst of twenty writes made $refreshes refreshes")
        }

    @Test
    fun `a History that is stopped shows no new row until it starts again`() =
        flowTest { graph ->
            val history = graph.historyScreen()
            graph.recorder.record(session(first, "c1", 1.0, title = "First")).ok()
            history.await("the first row") { it.rows.size == 1 }

            history.send(HistoryEvent.ScreenStopped)
            delay(200.milliseconds)
            graph.recorder.record(session(second, "c1", 1.0, title = "Second")).ok()
            delay(1.seconds)
            assertEquals(1, history.state.rows.size)

            history.send(HistoryEvent.ScreenStarted)

            assertEquals(2, history.await("both rows") { it.rows.size == 2 }.rows.size)
        }
}
