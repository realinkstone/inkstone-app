package moe.boundless.feature.sources.catalog

import moe.boundless.data.testing.testListing
import kotlin.test.Test
import kotlin.test.assertEquals

class RepoCatalogLanguageTest {
    private fun langs() =
        manifestOf(
            testListing(id = "fr1", name = "Fr One", language = "fr"),
            testListing(id = "es1", name = "Es One", language = "es"),
            testListing(id = "es2", name = "Es Two", language = "es"),
            testListing(id = "multi", name = "Multi One", language = "multi"),
            testListing(id = "none", name = "None One", language = null),
            testListing(id = "en2", name = "En Two", language = "en"),
            testListing(id = "en1", name = "En One", language = "en-US"),
            testListing(id = "ar1", name = "Ar One", language = "ar"),
        )

    @Test
    fun `off keeps the single list`() =
        runCatalogTest(manifest = langs()) {
            assertEquals(listOf(null), state.rows.map { it.groupTitle }.distinct())
        }

    @Test
    fun `a to z puts English then Multi then the rest by name`() =
        runCatalogTest(manifest = langs()) {
            send(RepoCatalogEvent.LanguageOrderChanged(LanguageOrder.Alphabetical))

            assertEquals(listOf("en1", "en2", "multi", "none", "ar1", "fr1", "es1", "es2"), rowIds)
            assertEquals(
                listOf("English" to 2, "Multi" to 2, "Arabic" to 1, "French" to 1, "Spanish" to 2),
                state.rows.filter { it.groupTitle != null }.map { it.groupTitle!! to it.groupCount },
            )
        }

    @Test
    fun `by count puts the biggest other language first`() =
        runCatalogTest(manifest = langs()) {
            send(RepoCatalogEvent.LanguageOrderChanged(LanguageOrder.ByCount))

            assertEquals(listOf("en1", "en2", "multi", "none", "es1", "es2", "ar1", "fr1"), rowIds)
        }
}
