package moe.boundless.integration

import kotlinx.coroutines.flow.first
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.data.testing.testNewEntry
import moe.boundless.feature.search.SearchDestination
import moe.boundless.feature.search.SearchEmptyReason
import moe.boundless.feature.search.SearchEvent
import moe.boundless.feature.search.SearchPhase
import moe.boundless.feature.search.SearchUiState
import moe.boundless.feature.search.SourceSearchStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The Search tab over two real QuickJS sources behind the fake network: one query is asked of both, the answers are grouped per
 * source, and a source that throws leaves the other source's results standing.
 */
class SearchFlowTest {
    private val firstTitles = listOf(FlowTitles.berserk, FlowTitles.vagabond)
    private val secondTitles =
        listOf(FlowTitle("bog", "Berserk of Gluttony", listOf("Action")), FlowTitle("other", "Another", listOf("Action")))

    private suspend fun RealGraph.installBothSources() {
        FlowSite(firstTitles).serve(network)
        FlowSite(secondTitles, api = FlowSource.SECOND_API, cdn = FlowSource.SECOND_CDN).serve(network)
        install(FlowSource.published)
        install(FlowSource.second)
    }

    private val SearchUiState.sectionNames: List<String> get() = sections.map { it.sourceName }

    @Test
    fun `one query is asked of every installed source and the answers are grouped per source`() =
        flowTest { graph ->
            graph.installBothSources()
            val search = graph.searchScreen()
            search.await("the sources") { it.options.sources.size == 2 }

            search.send(SearchEvent.Submit("berserk"))

            val done = search.await("both answers") { it.phase == SearchPhase.Done && it.sections.size == 2 }
            assertEquals(listOf("Flow Source", "Second Source"), done.sectionNames)
            assertEquals(listOf("Berserk"), done.sections[0].results.map { it.title })
            assertEquals(listOf("Berserk of Gluttony"), done.sections[1].results.map { it.title })
            assertTrue(done.sections.all { it.status == SourceSearchStatus.Done })
            assertEquals(1, done.sections[0].resultCount)
            assertTrue(done.failures.isEmpty())
            assertNull(done.emptyReason)
            assertTrue(done.pendingSourceNames.isEmpty())
            assertEquals(
                FlowSource.CDN + "/covers/berserk.jpg",
                done.sections[0]
                    .results
                    .single()
                    .cover
                    ?.url,
            )
            assertEquals(
                FlowSource.SECOND_CDN + "/covers/bog.jpg",
                done.sections[1]
                    .results
                    .single()
                    .cover
                    ?.url,
            )
            assertEquals(listOf("berserk"), graph.searchHistory.recent.first())
            assertTrue(graph.spans.begun.contains("screen.search.run"))
        }

    @Test
    fun `a source that throws keeps the results of the other source and is named as unavailable`() =
        flowTest { graph ->
            graph.installBothSources()
            graph.network.route("${FlowSource.SECOND_API}/series?") { FakeHttpTransport.ok("boom", status = 500) }
            val search = graph.searchScreen()
            search.await("the sources") { it.options.sources.size == 2 }

            search.send(SearchEvent.Submit("berserk"))

            val done = search.await("the run to end") { it.phase == SearchPhase.Done }
            assertEquals(listOf("Flow Source"), done.sectionNames.filter { it == "Flow Source" })
            assertEquals(
                listOf("Berserk"),
                done.sections
                    .single { it.sourceId == FlowSource.ID }
                    .results
                    .map { it.title },
            )
            assertEquals(listOf(FlowSource.SECOND_ID), done.failures.map { it.sourceId })
            assertEquals("Second Source", done.failures.single().sourceName)
            assertNull(done.emptyReason)
        }

    @Test
    fun `every source failing is an all failed state and a refresh asks again`() =
        flowTest { graph ->
            graph.installBothSources()
            graph.network.route("${FlowSource.API}/series?") { FakeHttpTransport.ok("boom", status = 500) }
            graph.network.route("${FlowSource.SECOND_API}/series?") { FakeHttpTransport.ok("boom", status = 500) }
            val search = graph.searchScreen()
            search.await("the sources") { it.options.sources.size == 2 }

            search.send(SearchEvent.Submit("berserk"))

            val failed = search.await("all failed") { it.phase == SearchPhase.Done && it.emptyReason != null }
            assertEquals(SearchEmptyReason.AllSourcesFailed, failed.emptyReason)
            assertEquals(2, failed.failures.size)

            FlowSite(firstTitles).serve(graph.network)
            search.send(SearchEvent.Refresh)
            val back = search.await("the first source back") { state -> state.sections.any { it.results.isNotEmpty() } }
            assertEquals(
                listOf("Berserk"),
                back.sections
                    .single { it.sourceId == FlowSource.ID }
                    .results
                    .map { it.title },
            )
        }

    @Test
    fun `with no source installed the tab says so and a title saved in the library is suggested while typing`() =
        flowTest { graph ->
            val search = graph.searchScreen()
            search.send(SearchEvent.Submit("berserk"))
            assertEquals(SearchEmptyReason.NoSourcesInstalled, search.await("no sources") { it.emptyReason != null }.emptyReason)

            graph.library.add(testNewEntry(mangaId = "berserk", sourceId = FlowSource.ID, title = "Berserk")).ok()
            graph.library.add(testNewEntry(mangaId = "monster", sourceId = FlowSource.ID, title = "Monster")).ok()
            search.send(SearchEvent.QueryChanged("ber"))
            val suggested = search.await("the suggestion") { it.librarySuggestions.isNotEmpty() }
            assertEquals(listOf("Berserk"), suggested.librarySuggestions.map { it.title })

            search.send(SearchEvent.OpenSuggestion(SeriesRef(FlowSource.ID, "berserk")))
            val asked = search.await("the page of the suggestion") { it.navRequest != null }
            assertEquals(SearchDestination.OpenSeries(SeriesRef(FlowSource.ID, "berserk")), asked.navRequest?.destination)
        }

    @Test
    fun `typing starts a search after the pause and the query is kept only when it found something`() =
        flowTest { graph ->
            graph.installBothSources()
            val search = graph.searchScreen()
            search.await("the sources") { it.options.sources.size == 2 }

            search.send(SearchEvent.QueryChanged("berserk"))
            val found = search.await("the typed search") { it.phase == SearchPhase.Done && it.sections.isNotEmpty() }
            assertEquals("berserk", found.searchedQuery)
            eventually("the query to be remembered") { graph.searchHistory.recent.first() == listOf("berserk") }

            search.send(SearchEvent.QueryChanged("zzzz nothing"))
            val none = search.await("an empty answer") { it.searchedQuery == "zzzz nothing" && it.phase == SearchPhase.Done }
            assertEquals(SearchEmptyReason.NoResults, none.emptyReason)
            assertEquals(listOf("berserk"), graph.searchHistory.recent.first())
        }

    @Test
    fun `nothing is remembered while incognito is on`() =
        flowTest { graph ->
            graph.installBothSources()
            graph.incognito.set(true)
            val search = graph.searchScreen()
            search.await("the sources") { it.options.sources.size == 2 }

            search.send(SearchEvent.Submit("berserk"))

            search.await("the answers") { it.phase == SearchPhase.Done && it.sections.size == 2 }
            assertTrue(
                graph.searchHistory.recent
                    .first()
                    .isEmpty(),
            )
        }
}
