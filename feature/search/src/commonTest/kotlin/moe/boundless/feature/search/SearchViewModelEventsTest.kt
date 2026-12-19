@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.search

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.search.SearchSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchViewModelEventsTest {
    @Test
    fun `OpenTitle requests the page of the title`() =
        runSearchTab {
            answer("a", manga("7", "Ode One"))
            submit("ode")

            send(SearchEvent.OpenTitle("a", "7"))

            assertEquals(SearchDestination.OpenSeries(SeriesRef("a", "7")), state.navRequest?.destination)
        }

    @Test
    fun `OpenTitle for a title that is not on screen does nothing`() =
        runSearchTab {
            answer("a", manga("7", "Ode One"))
            submit("ode")

            send(SearchEvent.OpenTitle("a", "nope"))
            send(SearchEvent.OpenTitle("b", "7"))

            assertNull(state.navRequest)
        }

    @Test
    fun `OpenTitle on a blurred cover does nothing until it is revealed`() =
        runSearchTab(rules = ContentRules(ContentSettings(), signedIn = true)) {
            answer("a", manga("7", "Ode Mature", rating = ContentRating.Mature))
            submit("ode")

            send(SearchEvent.OpenTitle("a", "7"))
            assertNull(state.navRequest)

            send(SearchEvent.RevealCover("a", "7"))
            send(SearchEvent.OpenTitle("a", "7"))
            assertEquals(SearchDestination.OpenSeries(SeriesRef("a", "7")), state.navRequest?.destination)
        }

    @Test
    fun `OpenSource requests the browse screen of an installed source`() =
        runSearchTab {
            send(SearchEvent.OpenSource("b"))

            assertEquals(SearchDestination.OpenSource("b"), state.navRequest?.destination)
        }

    @Test
    fun `OpenSource for a source that is not installed does nothing`() =
        runSearchTab {
            send(SearchEvent.OpenSource("zzz"))

            assertNull(state.navRequest)
        }

    @Test
    fun `OpenSources requests the Sources page`() =
        runSearchTab(sources = emptyList()) {
            send(SearchEvent.OpenSources)

            assertEquals(SearchDestination.OpenSources, state.navRequest?.destination)
        }

    @Test
    fun `OpenSuggestion requests the page of the saved title`() =
        runSearchTab {
            send(SearchEvent.OpenSuggestion(SeriesRef("a", "9")))

            assertEquals(SearchDestination.OpenSeries(SeriesRef("a", "9")), state.navRequest?.destination)
        }

    @Test
    fun `NavHandled clears only the request with its id`() =
        runSearchTab {
            send(SearchEvent.OpenSources)
            val request = state.navRequest!!

            send(SearchEvent.NavHandled(request.id + 1))
            assertEquals(request, state.navRequest)

            send(SearchEvent.NavHandled(request.id))
            assertNull(state.navRequest)
        }

    @Test
    fun `the same place asked twice is two requests`() =
        runSearchTab {
            send(SearchEvent.OpenSources)
            val first = state.navRequest!!
            send(SearchEvent.NavHandled(first.id))

            send(SearchEvent.OpenSources)

            assertNotEquals(first.id, state.navRequest!!.id)
        }

    @Test
    fun `QueryChanged echoes the text at once`() =
        runSearchTab {
            sendNow(SearchEvent.QueryChanged("nar"))

            assertEquals("nar", state.query)
            assertEquals(SearchPhase.Idle, state.phase)
        }

    @Test
    fun `Submit echoes the text and searches`() =
        runSearchTab {
            submit("naruto")

            assertEquals("naruto", state.query)
            assertEquals("naruto", state.searchedQuery)
            assertEquals(SearchPhase.Done, state.phase)
        }

    @Test
    fun `a fresh tab shows nothing while the stores have not answered`() =
        runSearchTest { dispatcher ->
            val gate = CompletableDeferred<Unit>()
            val fixture =
                SearchFixture(
                    this,
                    dispatcher,
                    listOf(source("a")),
                    ContentRules(),
                    SearchSettings(),
                    emptyList(),
                    LibraryContentSettings(),
                    gate,
                )
            try {
                fixture.settle()
                assertNull(fixture.state.emptyReason)
                assertEquals(SearchPhase.Idle, fixture.state.phase)

                gate.complete(Unit)
                fixture.settle()
                assertTrue(
                    fixture.state.options.sources
                        .isNotEmpty(),
                )
            } finally {
                fixture.leave()
            }
        }

    @Test
    fun `a search asked before the stores answered runs once they have`() =
        runSearchTest { dispatcher ->
            val gate = CompletableDeferred<Unit>()
            val fixture =
                SearchFixture(
                    this,
                    dispatcher,
                    listOf(source("a")),
                    ContentRules(),
                    SearchSettings(),
                    emptyList(),
                    LibraryContentSettings(),
                    gate,
                )
            try {
                fixture.answer("a", manga("1", "Ode One"))

                fixture.sendNow(SearchEvent.Submit("ode"))
                assertTrue(fixture.runtime.requested.isEmpty())

                gate.complete(Unit)
                fixture.settle()

                assertEquals(listOf("a"), fixture.sectionIds)
                assertEquals(listOf("ode"), fixture.history.current)
            } finally {
                fixture.leave()
            }
        }
}
