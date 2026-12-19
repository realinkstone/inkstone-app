package moe.boundless.integration

import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.data.testing.scaledBudget
import moe.boundless.feature.sources.catalog.CatalogPhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * The budget of ADR 0008 for a repository manifest of 5,000 sources, through the real catalog repository and the real
 * catalog state holder: the text is fetched, parsed, gated, sorted and mapped to rows in under 100 ms. Two warm up runs let
 * the JIT settle, then the best of five counts, as the budget is about the code and not about a cold virtual machine.
 */
class CatalogBudgetTest {
    private val sourceCount = 5_000
    private val warmUps = 2
    private val measuredRuns = 5
    private val budget = scaledBudget(100.milliseconds)
    private val bigRepo = "https://big.example/repo"

    /** A manifest whose names are spread by a multiplier coprime to the count, so the sort has real work to do. */
    private fun manifest(): ByteArray {
        val mediums = listOf("comics", "novel", "both")
        val ratings = listOf("safe", "mature", "adult")
        val text =
            buildString {
                append("""{"sources":[""")
                for (index in 0 until sourceCount) {
                    if (index > 0) append(',')
                    append("""{"id":"source-$index","name":"Source ${index * 7919 % sourceCount}","version":"1.${index % 10}.0",""")
                    append(""""medium":"${mediums[index % mediums.size]}","contentRating":"${ratings[index % ratings.size]}",""")
                    append(""""description":"A source number $index that reads titles from a site","capabilities":["search","latest"],""")
                    append(""""language":"en","sha256":"${"%064x".format(index)}","hosts":["api$index.example"]}""")
                }
                append("]}")
            }
        return text.encodeToByteArray()
    }

    private fun RealGraph.serveBigManifest() {
        val bytes = manifest()
        network.route("$bigRepo/versioning.json") { FakeHttpTransport.bytes(bytes) }
    }

    private fun Collection<Duration>.assertBest(what: String) {
        val best = min()
        assertTrue(best < budget, "$what took $best at best of $measuredRuns runs, over the budget of $budget")
    }

    @Test
    fun `the real catalog repository parses a manifest of five thousand sources in under a hundred milliseconds`() =
        flowTest { graph ->
            graph.serveBigManifest()
            val timings = mutableListOf<Duration>()
            repeat(warmUps + measuredRuns) { run ->
                val mark = TimeSource.Monotonic.markNow()
                val listings = graph.catalog.fetchSources(bigRepo).ok()
                val elapsed = mark.elapsedNow()

                assertEquals(sourceCount, listings.size)
                if (run >= warmUps) timings += elapsed
            }

            timings.assertBest("Parsing the manifest")
        }

    @Test
    fun `the catalog screen shows five thousand sources in under a hundred milliseconds from opening`() =
        flowTest { graph ->
            graph.serveBigManifest()
            graph.contentPreferences.setUnrestrictedUnlocked(true)
            graph.contentPreferences.setShowAdultSources(true)
            val timings = mutableListOf<Duration>()
            repeat(warmUps + measuredRuns) { run ->
                val mark = TimeSource.Monotonic.markNow()
                val catalog = graph.repoCatalog(bigRepo)
                val ready = catalog.await("the manifest") { it.phase == CatalogPhase.Ready && it.rows.size == sourceCount }
                val elapsed = mark.elapsedNow()

                // The work was real: every source is a row, gated, sorted and mapped.
                assertEquals(sourceCount, ready.totalListed)
                assertEquals(0, ready.hiddenRestricted)
                catalog.leave()
                if (run >= warmUps) timings += elapsed
            }

            timings.assertBest("Opening the catalog")
        }
}
