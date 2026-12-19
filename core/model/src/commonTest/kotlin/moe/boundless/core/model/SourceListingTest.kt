package moe.boundless.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class SourceListingTest {
    private fun listing(
        name: String,
        rating: SourceContentRating,
    ) = SourceListing(
        id = name.lowercase(),
        name = name,
        version = "1.0.0",
        medium = SourceMedium.Comics,
        description = null,
        capabilities = emptyList(),
        website = null,
        iconUrl = null,
        contentRating = rating,
        language = null,
        sha256 = null,
        hosts = emptyList(),
        settingsSchema = emptyList(),
    )

    private val safeB = listing("beta", SourceContentRating.Safe)
    private val safeA = listing("Alpha", SourceContentRating.Safe)
    private val mature = listing("Mature one", SourceContentRating.Mature)
    private val restricted = listing("Adult", SourceContentRating.Restricted)

    @Test
    fun `visible hides restricted listings unless adult sources are enabled`() {
        val all = listOf(safeB, restricted, mature)

        assertEquals(listOf(safeB, mature), all.visible(showAdultSources = false))
        assertEquals(all, all.visible(showAdultSources = true))
    }

    @Test
    fun `sorted for browsing groups by rating then name ignoring case`() {
        val sorted = listOf(restricted, safeB, mature, safeA).sortedForBrowsing()

        assertEquals(listOf(safeA, safeB, mature, restricted), sorted)
    }
}
