@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.search

import kotlinx.coroutines.ExperimentalCoroutinesApi
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.data.testing.scaledBudget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime

class SearchViewModelBudgetTest {
    private val sourceCount = 200
    private val perSource = 100

    @Test
    fun `two hundred sources of a hundred results each are mapped and published within fifty milliseconds`() =
        runSearchTab(sources = List(sourceCount) { source("s$it") }) {
            val titles = List(perSource) { manga("m$it", "Ode number $it", author = "Author $it", tags = listOf("Action", "Fantasy")) }
            for (client in clients.values) {
                client.searchHandler = { Outcome.Success(SourceSearchPage(titles, null)) }
            }
            repeat(3) { submit("ode") }

            var best: Duration = Duration.INFINITE
            repeat(5) {
                val took = measureTime { submit("ode") }
                if (took < best) best = took
            }

            assertEquals(sourceCount, state.sections.size)
            assertTrue(state.sections.all { it.results.size == perSource })
            assertEquals(SearchPhase.Done, state.phase)
            assertTrue(best < scaledBudget(50.milliseconds), "took $best")
        }

    @Test
    fun `each of the two hundred answers is one state and none is lost`() =
        // The query is already saved, so submitting it publishes no state of its own for the recent searches.
        runSearchTab(sources = List(sourceCount) { source("s$it") }, recent = listOf("ode")) {
            val titles = List(perSource) { manga("m$it", "Ode number $it") }
            for (client in clients.values) {
                client.searchHandler = { Outcome.Success(SourceSearchPage(titles, null)) }
            }
            val states = recordStates()
            val before = states.size

            submit("ode")

            // One state when the search starts, then one per answering source.
            assertEquals(before + 1 + sourceCount, states.size)
            assertEquals((1..sourceCount).toList(), states.drop(before + 1).map { it.sections.size })
        }
}
