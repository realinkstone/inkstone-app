package moe.boundless.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class InstalledSourceTest {
    private fun installed(
        rating: SourceContentRating,
        override: SourceContentRating?,
    ) = InstalledSource(
        id = "ext",
        name = "Some Source",
        version = "1.0.0",
        repoUrl = "https://example.com/repo",
        medium = SourceMedium.Comics,
        description = null,
        website = null,
        iconUrl = null,
        rating = rating,
        language = null,
        sha256 = null,
        hosts = emptyList(),
        settingsSchema = emptyList(),
        ratingOverride = override,
    )

    @Test
    fun `the effective rating prefers the readers override`() {
        val source = installed(rating = SourceContentRating.Safe, override = SourceContentRating.Mature)

        assertEquals(SourceContentRating.Mature, source.effectiveRating)
        assertEquals(SourceContentRating.Safe, source.rating)
    }

    @Test
    fun `the effective rating falls back to the declared rating`() {
        val source = installed(rating = SourceContentRating.Safe, override = null)

        assertEquals(SourceContentRating.Safe, source.effectiveRating)
    }
}
