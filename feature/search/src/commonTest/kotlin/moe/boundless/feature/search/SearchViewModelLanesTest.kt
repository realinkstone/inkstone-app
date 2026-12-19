@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.search

import kotlinx.coroutines.ExperimentalCoroutinesApi
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceSearchPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class SearchViewModelLanesTest {
    @Test
    fun `a paused lane is passed over and waited for while the rest show at once`() =
        runSearchTab {
            answer("a", manga("1", "Ode A"))
            answer("b", manga("2", "Ode B"))
            lanes.pause("a", clock.now() + 30.seconds)

            sendNow(SearchEvent.Submit("ode"))

            assertEquals(listOf("b", "c"), askedSources())
            assertEquals(listOf("b"), sectionIds)
            assertEquals(SearchPhase.Searching, state.phase)
            assertEquals(listOf("Source A"), state.pendingSourceNames)

            pass(29.seconds)
            assertEquals(listOf("b", "c"), askedSources())

            pass(1.seconds)
            assertEquals(listOf("b", "c", "a"), askedSources())
            assertEquals(listOf("a", "b"), sectionIds)
            assertEquals(SearchPhase.Done, state.phase)
        }

    @Test
    fun `a lane that resumes is asked without waiting for the clock`() =
        runSearchTab(sources = List(6) { source("s$it") }) {
            for (client in clients.values) {
                client.searchHandler = { Outcome.Success(SourceSearchPage(emptyList(), null)) }
            }
            lanes.pause("s0", clock.now() + 60.seconds)
            val gates = (1..4).associate { "s$it" to hold("s$it") }

            sendNow(SearchEvent.Submit("ode"))
            assertTrue("s0" !in runtime.requested)
            lanes.resume("s0")
            gates.getValue("s1").complete(Unit)
            runNow()

            assertEquals(listOf("s1", "s2", "s3", "s4", "s0"), runtime.requested.take(5))
        }

    @Test
    fun `a paced lane does not hold a source back`() =
        runSearchTab {
            answer("a", manga("1", "Ode A"))
            lanes.pace("a", 5.seconds)

            sendNow(SearchEvent.Submit("ode"))

            assertEquals(listOf("a", "b", "c"), askedSources())
            assertEquals(listOf("a"), sectionIds)
        }

    @Test
    fun `at most four searches are in flight`() =
        runSearchTab(sources = List(9) { source("s$it") }) {
            val gates = clients.keys.associateWith { hold(it) }

            sendNow(SearchEvent.Submit("ode"))
            assertEquals(4, runtime.requested.size)

            gates.getValue(runtime.requested.first()).complete(Unit)
            runNow()
            assertEquals(5, runtime.requested.size)
            assertEquals(8, state.pendingSourceNames.size)
        }

    @Test
    fun `the sources are asked in the order of the sources page`() =
        runSearchTab(sources = listOf(source("z"), source("m"), source("a"))) {
            sendNow(SearchEvent.Submit("ode"))

            assertEquals(listOf("z", "m", "a"), runtime.requested)
        }

    @Test
    fun `a pinned source comes first as the sources page lists it`() =
        runSearchTab(sources = listOf(source("a"), source("b"), source("c"))) {
            installed.setPinned("c", true)
            settle()

            sendNow(SearchEvent.Submit("ode"))

            assertEquals("c", runtime.requested.first())
        }
}
