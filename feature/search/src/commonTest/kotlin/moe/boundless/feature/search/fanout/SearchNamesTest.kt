package moe.boundless.feature.search.fanout

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.data.sources.catalog.SearchNameLookup
import kotlin.test.Test
import kotlin.test.assertEquals

class SearchNamesTest {
    @Test
    fun `the query itself and its spellings are not other names`() {
        val names = listOf("Sousou no Frieren", "sousou no frieren!", "Frieren: Beyond Journey's End")

        assertEquals(listOf("Frieren: Beyond Journey's End"), pickAlternates("Sousou no Frieren", names))
    }

    @Test
    fun `at most two other names one of each spelling`() {
        val names = listOf("A Title", "Beta Title", "beta title", "Gamma Title", "Delta Title")

        assertEquals(listOf("Beta Title", "Gamma Title"), pickAlternates("A Title", names))
    }

    @Test
    fun `a Latin query is not given native names`() {
        val names = listOf("葬送のフリーレン", "Frieren", "Sousou no Frieren")

        assertEquals(listOf("Sousou no Frieren"), pickAlternates("Frieren", names))
    }

    @Test
    fun `a native query may get any name`() {
        assertEquals(listOf("Frieren"), pickAlternates("葬送のフリーレン", listOf("葬送のフリーレン", "Frieren")))
    }

    @Test
    fun `a name too short to search is left out`() {
        assertEquals(emptyList(), pickAlternates("Frieren", listOf("F")))
    }

    @Test
    fun `an answer is kept for the session and a failure is not`() =
        runTest {
            var asked = 0
            var fail = true
            val lookup =
                SearchNameLookup { _, _ ->
                    asked++
                    if (fail) {
                        Outcome.Failure(
                            AppError.Network("down"),
                        )
                    } else {
                        Outcome.Success(listOf("Frieren", "Sousou no Frieren"))
                    }
                }
            val names = CatalogSearchNames(lookup)

            assertEquals(emptyList(), names.alternatesOf("Frieren", SearchContentKind.All))
            fail = false
            assertEquals(listOf("Sousou no Frieren"), names.alternatesOf("Frieren", SearchContentKind.All))
            assertEquals(listOf("Sousou no Frieren"), names.alternatesOf("FRIEREN", SearchContentKind.All))

            // The failed first try asked once (comic, then novel), the second asked once, the third none.
            assertEquals(3, asked)
        }

    @Test
    fun `a search of all kinds asks as a novel when no comic is known`() =
        runTest {
            val novels = mutableListOf<Boolean>()
            val lookup =
                SearchNameLookup { _, novel ->
                    novels += novel
                    Outcome.Success(if (novel) listOf("Lord of Mysteries", "Guimi Zhi Zhu") else null)
                }

            assertEquals(listOf("Guimi Zhi Zhu"), CatalogSearchNames(lookup).alternatesOf("Lord of Mysteries", SearchContentKind.All))
            assertEquals(listOf(false, true), novels)
        }

    @Test
    fun `a novels search asks only as a novel and a comics search only as a comic`() =
        runTest {
            val novels = mutableListOf<Boolean>()
            val lookup =
                SearchNameLookup { _, novel ->
                    novels += novel
                    Outcome.Success(null)
                }
            val names = CatalogSearchNames(lookup)

            names.alternatesOf("One", SearchContentKind.Novels)
            names.alternatesOf("Two", SearchContentKind.Comics)

            assertEquals(listOf(true, false), novels)
        }

    @Test
    fun `a database that does not answer in time gives no names`() =
        runTest {
            val never = CompletableDeferred<Unit>()
            val lookup =
                SearchNameLookup { _, _ ->
                    never.await()
                    Outcome.Success(null)
                }

            assertEquals(
                emptyList(),
                CatalogSearchNames(lookup, timeout = kotlin.time.Duration.parse("1s")).alternatesOf("Slow", SearchContentKind.All),
            )
        }
}
