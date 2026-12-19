@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.search

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.tracing.TraceNames
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class SearchViewModelTypingTest {
    @Test
    fun `a search starts four hundred milliseconds after the last change`() =
        runSearchTab {
            answer("a", manga("1", "Naruto"))

            sendNow(SearchEvent.QueryChanged("naru"))
            pass(399.milliseconds)
            assertTrue(runtime.requested.isEmpty())
            assertEquals(SearchPhase.Idle, state.phase)

            pass(1.milliseconds)
            assertEquals(listOf("a", "b", "c"), runtime.requested)
            assertEquals(listOf<String?>("naru"), asked("a"))
            assertEquals(listOf("a"), sectionIds)
        }

    @Test
    fun `a debounce that typing restarts searches once`() =
        runSearchTab {
            answer("a", manga("1", "Naruto"))

            sendNow(SearchEvent.QueryChanged("n"))
            pass(300.milliseconds)
            sendNow(SearchEvent.QueryChanged("na"))
            pass(300.milliseconds)
            sendNow(SearchEvent.QueryChanged("nar"))
            pass(399.milliseconds)
            assertTrue(runtime.requested.isEmpty())

            pass(1.milliseconds)
            settle()

            assertEquals(listOf<String?>("nar"), asked("a"))
            assertEquals(listOf<String?>("nar"), asked("b"))
        }

    @Test
    fun `typing the same text again changes nothing`() =
        runSearchTab {
            answer("a", manga("1", "Naruto"))
            sendNow(SearchEvent.QueryChanged("nar"))
            pass(300.milliseconds)

            sendNow(SearchEvent.QueryChanged("nar"))
            pass(100.milliseconds)

            assertEquals(listOf<String?>("nar"), asked("a"))
        }

    @Test
    fun `a blank field clears the results and shows the recent searches`() =
        runSearchTab(recent = listOf("bleach")) {
            answer("a", manga("1", "Naruto"))
            type("naru")
            assertEquals(listOf("a"), sectionIds)

            type("")

            assertEquals(SearchPhase.Idle, state.phase)
            assertTrue(state.sections.isEmpty())
            assertEquals("", state.searchedQuery)
            assertEquals(listOf("naru", "bleach"), state.recent)
            assertTrue(state.pendingSourceNames.isEmpty())
        }

    @Test
    fun `a blank field cancels the search in flight and drops its answer`() =
        runSearchTab {
            answer("a", manga("1", "Naruto"))
            val gate = hold("a")
            sendNow(SearchEvent.Submit("naru"))
            assertEquals(SearchPhase.Searching, state.phase)

            sendNow(SearchEvent.QueryChanged(""))
            gate.complete(Unit)
            settle()

            assertEquals(SearchPhase.Idle, state.phase)
            assertTrue(state.sections.isEmpty())
        }

    @Test
    fun `a blank field cancels a search that was waiting for its debounce`() =
        runSearchTab {
            answer("a", manga("1", "Naruto"))
            sendNow(SearchEvent.QueryChanged("naru"))
            pass(200.milliseconds)

            sendNow(SearchEvent.QueryChanged(""))
            pass(600.milliseconds)

            assertTrue(runtime.requested.isEmpty())
        }

    @Test
    fun `submit searches at once without waiting for the debounce`() =
        runSearchTab {
            answer("a", manga("1", "Naruto"))
            sendNow(SearchEvent.QueryChanged("nar"))
            pass(100.milliseconds)

            sendNow(SearchEvent.Submit("naruto"))

            assertEquals(listOf<String?>("naruto"), asked("a"))
            pass(600.milliseconds)
            assertEquals(listOf<String?>("naruto"), asked("a"))
        }

    @Test
    fun `a title left by another page is searched at once and taken`() =
        runSearchTab {
            answer("a", manga("1", "Tower of God"))

            handoff.request("Tower of God")
            settle()

            assertEquals(listOf<String?>("Tower of God"), asked("a"))
            assertEquals(null, handoff.pending.value)
        }

    @Test
    fun `a title left by another page is echoed as asked from outside so the field shows it`() =
        runSearchTab {
            answer("a", manga("1", "Tower of God"))
            sendNow(SearchEvent.QueryChanged("nar"))
            settle()
            assertEquals(0, state.asked)

            handoff.request("Tower of God")
            settle()

            assertEquals("Tower of God", state.query)
            assertEquals(1, state.asked)

            send(SearchEvent.Submit("naruto"))
            assertEquals(1, state.asked)
        }

    @Test
    fun `submit with blank text searches nothing and keeps the results`() =
        runSearchTab {
            answer("a", manga("1", "Naruto"))
            submit("naruto")

            send(SearchEvent.Submit("   "))

            assertEquals(listOf("a"), sectionIds)
            assertEquals(listOf<String?>("naruto"), asked("a"))
        }

    @Test
    fun `a new query cancels the run of the old one and drops its answer`() =
        runSearchTab {
            val first = CompletableDeferred<Unit>()
            clients.getValue("a").searchHandler = { query ->
                // Ignores the cancellation, as a script that is mid request does.
                withContext(NonCancellable) { first.await() }
                Outcome.Success(SourceSearchPage(listOf(manga("1", "${query.title} old")), null))
            }
            sendNow(SearchEvent.Submit("naru"))
            assertEquals(SearchPhase.Searching, state.phase)

            clients.getValue("a").searchHandler =
                { query -> Outcome.Success(SourceSearchPage(listOf(manga("2", "${query.title} new")), null)) }
            send(SearchEvent.Submit("bleach"))
            first.complete(Unit)
            settle()

            assertEquals("bleach", state.searchedQuery)
            assertEquals(listOf("bleach new"), cards("a"))
        }

    @Test
    fun `a run that is replaced never asks the sources it had not reached`() =
        runSearchTab(sources = List(10) { source("s$it") }) {
            val gate = CompletableDeferred<Unit>()
            for (client in clients.values) {
                client.searchHandler = {
                    withContext(NonCancellable) { gate.await() }
                    Outcome.Success(SourceSearchPage(emptyList(), null))
                }
            }
            sendNow(SearchEvent.Submit("naru"))
            assertEquals(4, runtime.requested.size)

            send(SearchEvent.QueryChanged(""))
            gate.complete(Unit)
            settle()

            assertEquals(4, runtime.requested.size)
        }

    @Test
    fun `leaving the screen mid search publishes nothing`() =
        runSearchTab {
            answer("a", manga("1", "Naruto"))
            val gate = hold("b")
            sendNow(SearchEvent.Submit("naru"))
            val states = recordStates()
            val before = state

            leave()
            gate.complete(Unit)
            settle()

            assertEquals(before, state)
            assertEquals(1, states.size)
            assertEquals(SearchPhase.Searching, state.phase)
        }

    @Test
    fun `leaving the screen while the debounce waits searches nothing`() =
        runSearchTab {
            sendNow(SearchEvent.QueryChanged("naru"))
            pass(100.milliseconds)

            leave()
            settle()

            assertTrue(runtime.requested.isEmpty())
        }

    @Test
    fun `the run is traced from the query to the last answer`() =
        runSearchTab {
            answer("a", manga("1", "Naruto"))
            val gate = hold("b")
            assertTrue(tracer.events.isEmpty())

            sendNow(SearchEvent.Submit("naru"))
            assertEquals(listOf("begin ${TraceNames.SCREEN_SEARCH}"), tracer.events)

            gate.complete(Unit)
            settle()
            assertEquals(listOf("begin ${TraceNames.SCREEN_SEARCH}", "end ${TraceNames.SCREEN_SEARCH}"), tracer.events)
        }

    @Test
    fun `a run that is replaced ends its span and the new one begins its own`() =
        runSearchTab {
            val gate = hold("a")
            sendNow(SearchEvent.Submit("naru"))

            sendNow(SearchEvent.Submit("bleach"))
            gate.complete(Unit)
            settle()

            val name = TraceNames.SCREEN_SEARCH
            assertEquals(listOf(name, name), tracer.begun)
            assertEquals(2, tracer.events.count { it == "end $name" })
        }

    @Test
    fun `leaving the screen ends the span of a run in flight`() =
        runSearchTab {
            hold("a")
            sendNow(SearchEvent.Submit("naru"))

            leave()
            runNow()

            assertEquals(listOf("begin ${TraceNames.SCREEN_SEARCH}", "end ${TraceNames.SCREEN_SEARCH}"), tracer.events)
        }
}
