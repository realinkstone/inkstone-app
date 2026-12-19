package moe.boundless.feature.sources.catalog

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceListing
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.testing.scaledBudget
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testListing
import moe.boundless.feature.sources.home.runScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** The budget of ADR 0008 for the repository catalog: a manifest of 5,000 sources is mapped, gated, sorted and searched fast. */
class RepoCatalogPerformanceTest {
    private val sourceCount = 5_000
    private val warmUps = 2
    private val measuredRuns = 5

    private fun bigManifest(): List<SourceListing> =
        List(sourceCount) { index ->
            testListing(
                id = "source-$index",
                // A multiplier coprime to the count spreads the names, so the sort has real work to do.
                name = "Source ${index * 7919 % sourceCount}",
                version = "1.${index % 10}.0",
                medium = SourceMedium.entries[index % SourceMedium.entries.size],
                description = "A source number $index that reads titles from a site",
                rating = SourceContentRating.entries[index % SourceContentRating.entries.size],
                language = "en",
                capabilities = listOf("search", "latest"),
            )
        }

    @Test
    fun `five thousand listings are mapped gated sorted and searched in under a hundred milliseconds`() {
        val manifest = bigManifest()
        val installed = List(20) { testInstalled(id = "source-${it * 100}") }
        runScreenTest { dispatcher ->
            val timings = mutableListOf<Duration>()
            repeat(warmUps + measuredRuns) { run ->
                val mark = TimeSource.Monotonic.markNow()
                val fixture = CatalogFixture(REPO, installed, emptyList(), unlockedRules(), Outcome.Success(manifest), null, dispatcher)
                fixture.settle()
                fixture.send(RepoCatalogEvent.QueryChanged("source 4"))
                val elapsed = mark.elapsedNow()

                // The work was real: every source is listed before the search, and the search found some and not all.
                assertTrue(fixture.state.rows.isNotEmpty() && fixture.state.rows.size < sourceCount)
                assertEquals(sourceCount, fixture.state.totalListed)
                fixture.leave()
                if (run >= warmUps) timings += elapsed
            }

            val best = timings.min()
            val budget = scaledBudget(100.milliseconds)
            assertTrue(best < budget, "best of $measuredRuns runs took $best, the budget is $budget")
        }
    }
}
