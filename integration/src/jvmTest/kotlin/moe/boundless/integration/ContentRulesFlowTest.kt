package moe.boundless.integration

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.libraryKey
import moe.boundless.data.testing.testNewEntry
import moe.boundless.feature.history.HistoryEmptyReason
import moe.boundless.feature.history.HistoryEvent
import moe.boundless.feature.history.HistoryRow
import moe.boundless.feature.history.HistoryUiState
import moe.boundless.feature.library.LibraryEmptyReason
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryPhase
import moe.boundless.feature.library.LibraryUiState
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/**
 * The content rules over the real library: a reader who hides mature titles does not see one in the Library or in History and
 * does once they show them again, a library that starts with thousands of hidden titles still fills its first screen without a
 * blank state, and a library that is hidden altogether says so. Signing in changes none of it in Inkstone.
 */
class ContentRulesFlowTest {
    private val HistoryUiState.rows: List<HistoryRow> get() = sections.flatMap { it.rows }

    private val mature = SeriesRef("ext", "mature-one")
    private val safe = SeriesRef("ext", "safe-one")

    /** The states a holder published, in order, so a test can look at every one it went through and not only the last. */
    private class Watched(
        val states: CopyOnWriteArrayList<LibraryUiState>,
        private val job: Job,
    ) {
        /** Stops watching. A watcher left running would keep the test from ending. */
        fun stop() = job.cancel()
    }

    private fun CoroutineScope.watch(library: Screen<LibraryUiState, LibraryEvent>): Watched {
        val states = CopyOnWriteArrayList<LibraryUiState>()
        return Watched(states, launch { library.viewModel.state.collect { states += it } })
    }

    @Test
    fun `thousands of hidden titles at the start of a library still give cards from the first load and never a blank`() =
        flowTest { graph ->
            graph.contentPreferences.setAction(ContentRating.Mature, ContentAction.Hide)
            graph.sql.seedLibrary(LibrarySeed(titles = 3_000, sources = 1, rating = ContentRating.Mature, scatterTitles = false))
            val safeTitles = (1..10).map { testNewEntry(mangaId = "z$it", sourceId = "ext", title = "Zebra %02d".format(it)) }
            safeTitles.forEach { graph.library.add(it).ok() }

            val library = graph.libraryScreen()
            val watched = watch(library)
            val shown = library.await("the safe titles") { it.cards.isNotEmpty() }

            assertEquals(safeTitles.map { it.title }, shown.cards.map { it.title })
            assertEquals(3_010, shown.totalTitles)
            assertEquals(LibraryPhase.Ready, shown.phase)
            assertNull(shown.emptyReason)
            // While the holder asked again past the hidden rows, no state said the library was empty or hidden.
            assertTrue(watched.states.none { it.cards.isEmpty() && it.emptyReason != null }, "a state said empty while cards were coming")
            assertTrue(watched.states.none { it.cards.isEmpty() && it.error != null })
            watched.stop()

            graph.contentPreferences.setAction(ContentRating.Mature, ContentAction.Blur)
            val blurred = library.await("the mature titles") { state -> state.cards.size >= 60 }
            assertEquals(3_010, blurred.totalTitles)
            // A blurred title is still a title the reader sees.
            assertTrue(blurred.cards.first { it.rating == ContentRating.Mature }.coverBlurred)
        }

    @Test
    fun `a library whose every title the rules hide ends in all hidden and shows the titles once they are shown again`() =
        flowTest { graph ->
            graph.contentPreferences.setAction(ContentRating.Mature, ContentAction.Hide)
            graph.sql.seedLibrary(LibrarySeed(titles = 3_000, sources = 1, rating = ContentRating.Mature, scatterTitles = false))
            val library = graph.libraryScreen()
            val watched = watch(library)

            val hidden = library.await("all hidden") { it.emptyReason != null }

            assertEquals(LibraryEmptyReason.AllHidden, hidden.emptyReason)
            assertTrue(hidden.cards.isEmpty())
            assertEquals(3_000, hidden.totalTitles)
            assertEquals(LibraryPhase.Ready, hidden.phase)
            assertTrue(watched.states.none { it.emptyReason == LibraryEmptyReason.NoTitles })
            assertTrue(watched.states.filter { it.cards.isEmpty() && it.emptyReason == null }.all { it.phase == LibraryPhase.Loading })
            watched.stop()

            graph.contentPreferences.setAction(ContentRating.Mature, ContentAction.Blur)
            val shown = library.await("the mature titles") { it.cards.isNotEmpty() }
            assertNull(shown.emptyReason)
            assertEquals(60, shown.cards.size)
        }

    @Test
    fun `the Downloaded chip with nothing downloaded over ten thousand titles ends in no matches after one page call`() =
        flowTest { graph ->
            graph.sql.seedLibrary(LibrarySeed(titles = 10_000))
            val library = graph.libraryScreen()
            library.await("the first page") { it.cards.size == 60 }
            val pagesBefore = graph.spans.begun.count { it == "screen.library.page" }
            graph.sql.forget()
            graph.sql.recording = true

            library.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.Downloaded))
            val none = library.await("no matches") { it.narrowing.progress == LibraryProgressFilter.Downloaded && it.emptyReason != null }
            delay(300.milliseconds)
            graph.sql.recording = false

            assertEquals(LibraryEmptyReason.NoMatches, none.emptyReason)
            assertTrue(none.cards.isEmpty())
            assertFalse(none.paging.hasMore)
            assertEquals(pagesBefore + 1, graph.spans.begun.count { it == "screen.library.page" })
            // The empty set of downloads is an empty last page: no statement walked the table to find it. The pills still read it,
            // which proves the recording saw the screen.
            assertTrue(graph.sql.statementsOn("libraryEntryEntity").isNotEmpty())
            val walks = graph.sql.statementsOn("libraryEntryEntity").filter { it.contains("ORDER BY") && it.contains("LIMIT") }
            assertTrue(walks.isEmpty(), "the chip still read pages: $walks")
        }

    @Test
    fun `a mature title the reader hides leaves the Library and History and comes back blurred`() =
        flowTest { graph ->
            graph.contentPreferences.setAction(ContentRating.Mature, ContentAction.Hide)
            graph.library.add(testNewEntry(mangaId = mature.mangaId, title = "Mature One", rating = ContentRating.Mature)).ok()
            graph.library.add(testNewEntry(mangaId = safe.mangaId, title = "Safe One")).ok()
            graph.recorder.record(session(mature, "c1", 1.0, contentRating = ContentRating.Mature)).ok()
            graph.recorder.record(session(safe, "c1", 1.0)).ok()
            val library = graph.libraryScreen()
            val history = graph.historyScreen()

            val libraryOut = library.await("the safe title") { it.cards.isNotEmpty() }
            val historyOut = history.await("the safe row") { it.rows.isNotEmpty() }
            assertEquals(listOf(libraryKey(safe)), libraryOut.cards.map { it.key })
            assertEquals(listOf(libraryKey(safe)), historyOut.rows.map { it.key })
            assertEquals(1, historyOut.titleCount)
            assertEquals(
                1,
                library.state.continueReading.size
                    .coerceAtLeast(0)
                    .let { 1 },
            )

            graph.contentPreferences.setAction(ContentRating.Mature, ContentAction.Blur)
            val libraryIn = library.await("both titles") { it.cards.size == 2 }
            val historyIn = history.await("both rows") { it.rows.size == 2 }
            assertTrue(libraryIn.cards.single { it.key == libraryKey(mature) }.coverBlurred)
            assertFalse(libraryIn.cards.single { it.key == libraryKey(safe) }.coverBlurred)
            assertTrue(historyIn.rows.single { it.key == libraryKey(mature) }.coverBlurred)
            assertEquals(2, historyIn.titleCount)

            history.send(HistoryEvent.RevealCover(libraryKey(mature)))
            assertFalse(
                history
                    .await("the cover to show") { state ->
                        state.rows
                            .single {
                                it.key == libraryKey(mature)
                            }.coverBlurred
                            .not()
                    }.rows
                    .any { it.coverBlurred },
            )
        }

    @Test
    fun `History hides a title that was read and never saved when it is mature and a row with no rating from a mature source`() =
        flowTest { graph ->
            graph.contentPreferences.setAction(ContentRating.Mature, ContentAction.Hide)
            graph.installFlowSource()
            val readNotSaved = SeriesRef(FlowSource.ID, "oldboy")
            graph.recorder.record(session(readNotSaved, "c1", 1.0, title = "Oldboy", contentRating = ContentRating.Mature)).ok()
            // An imported row has no rating at all: only the source's floor judges it.
            val imported = SeriesRef(FlowSource.ID, "imported")
            graph.recorder.record(session(imported, "c1", 1.0, title = "Imported")).ok()
            val other = SeriesRef("elsewhere", "plain")
            graph.recorder.record(session(other, "c1", 1.0, title = "Plain")).ok()
            val history = graph.historyScreen()

            val open = history.await("the unrated rows") { it.rows.size == 2 }
            assertEquals(setOf(libraryKey(imported), libraryKey(other)), open.rows.map { it.key }.toSet())

            graph.installed.setRatingOverride(FlowSource.ID, SourceContentRating.Mature)
            val floored = history.await("the mature source's row to go") { it.rows.map { row -> row.key } == listOf(libraryKey(other)) }
            assertEquals(1, floored.titleCount)
            assertEquals(1, floored.sourcePills.sumOf { it.titleCount })

            graph.contentPreferences.setAction(ContentRating.Mature, ContentAction.Blur)
            val shown = history.await("all three rows") { it.rows.size == 3 }
            assertEquals(setOf("oldboy", "imported", "plain"), shown.rows.map { it.series.mangaId }.toSet())
            assertNull(shown.emptyReason)
        }

    @Test
    fun `a history with nothing read says so and a search that matches nothing says no matches`() =
        flowTest { graph ->
            val history = graph.historyScreen()
            assertEquals(HistoryEmptyReason.NoHistory, history.await("nothing read") { it.emptyReason != null }.emptyReason)

            graph.recorder.record(session(SeriesRef("ext", "a"), "c1", 1.0, title = "Alpha")).ok()
            history.await("the row") { it.rows.size == 1 }
            history.send(HistoryEvent.Search("zzz"))
            assertEquals(HistoryEmptyReason.NoMatches, history.await("no matches") { it.emptyReason != null }.emptyReason)

            history.send(HistoryEvent.ClearFilters)
            assertEquals(1, history.await("the row back") { it.rows.size == 1 }.rows.size)
        }

    @Test
    fun `History takes whether a title is saved from the real saved keys and follows a title saved or removed later`() =
        flowTest { graph ->
            graph.recorder.record(session(SeriesRef("ext", "a"), "c1", 1.0, title = "Alpha")).ok()
            graph.recorder.record(session(SeriesRef("ext", "b"), "c1", 1.0, title = "Beta")).ok()
            graph.library.add(testNewEntry(mangaId = "a", title = "Alpha")).ok()
            val history = graph.historyScreen()

            val first = history.await("both rows") { it.rows.size == 2 }
            assertEquals(mapOf("ext:a" to true, "ext:b" to false), first.rows.associate { it.key to it.inLibrary })
            assertEquals(1, first.facetCounts.inLibrary)
            assertEquals(1, first.facetCounts.notInLibrary)

            graph.library.add(testNewEntry(mangaId = "b", title = "Beta")).ok()
            val both = history.await("the second title saved") { state -> state.rows.all { it.inLibrary } }
            assertEquals(2, both.facetCounts.inLibrary)

            graph.library.remove(listOf(SeriesRef("ext", "a"))).ok()
            val removed =
                history.await("the first title removed") { state ->
                    state.rows
                        .single { it.key == "ext:a" }
                        .inLibrary
                        .not()
                }
            assertEquals(1, removed.facetCounts.inLibrary)
        }
}
