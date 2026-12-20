package moe.boundless.data.sources.runtime

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SortOption
import moe.boundless.core.model.SourceSearchQuery
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** `getSortOptions()` and the `sortId` a search carries. */
class InstalledSourceClientSortTest {
    @Test
    fun `reads the orders a source offers and skips one without an id`() =
        runTest {
            val h =
                ClientHarness(
                    this,
                    methods = setOf("getSortOptions"),
                    respond = { method, _ ->
                        if (method == "getSortOptions") {
                            resolved(
                                """[{"id":"rating","label":"Top Rated"},{"label":"no id"},{"id":"new"},{"id":"rating","label":"again"}]""",
                            )
                        } else {
                            resolved("""{"results":[]}""")
                        }
                    },
                )

            val sorts = assertIs<Outcome.Success<List<SortOption>>>(h.client.sortOptions()).value

            assertEquals(listOf(SortOption("rating", "Top Rated"), SortOption("new", "new")), sorts)
        }

    @Test
    fun `a source without the method offers no order`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved("""{"results":[]}""") })

            assertEquals(emptyList(), assertIs<Outcome.Success<List<SortOption>>>(h.client.sortOptions()).value)
        }

    @Test
    fun `a search carries the chosen order as sortId and leaves it out when none is chosen`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved("""{"results":[]}""") })

            h.client.search(SourceSearchQuery(sortId = "rating"))
            h.client.search(SourceSearchQuery())

            assertEquals(
                listOf(jsonObject("""{"feed":"recent","sortId":"rating"}"""), jsonObject("""{"feed":"recent"}""")),
                h.engine.calls.map { it.second[0] },
            )
        }
}
