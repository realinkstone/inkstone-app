package moe.boundless.feature.series.chapters

import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SeriesSourceFactsTest {
    private val unlocked = ContentRules(ContentSettings(unrestrictedUnlocked = true))

    // Inkstone opens restricted content by default, so the lock is only built on purpose here.
    private val locked = ContentRules(ContentSettings(unrestrictedUnlocked = false))

    private fun source(
        enabled: Boolean = true,
        rating: SourceContentRating = SourceContentRating.Safe,
        override: SourceContentRating? = null,
    ): InstalledSource = testInstalled(id = "src", enabled = enabled, rating = rating, ratingOverride = override)

    @Test
    fun `an installed enabled source opens`() {
        assertTrue(isOpenable(source(), ContentRules()))
    }

    @Test
    fun `a source that is not installed does not open`() {
        assertFalse(isOpenable(null, ContentRules()))
    }

    @Test
    fun `a disabled source does not open`() {
        assertFalse(isOpenable(source(enabled = false), ContentRules()))
    }

    @Test
    fun `a restricted source is closed until restricted content is unlocked`() {
        val restricted = source(rating = SourceContentRating.Restricted)

        assertFalse(isOpenable(restricted, locked))
        assertTrue(isOpenable(restricted, unlocked))
        assertTrue(isOpenable(restricted, ContentRules()))
    }

    @Test
    fun `a source the reader raised to restricted is closed while locked`() {
        assertFalse(isOpenable(source(override = SourceContentRating.Restricted), locked))
    }

    @Test
    fun `the facts change with the name the medium the switch and the ratings and not with a pin or a version`() {
        val base = source().seriesFacts()

        assertEquals(base, testInstalled(id = "src", pinned = true).seriesFacts())
        assertEquals(base, testInstalled(id = "src", version = "2.0.0").seriesFacts())
        assertFalse(base == testInstalled(id = "src", name = "Other").seriesFacts())
        assertFalse(base == testInstalled(id = "src", medium = SourceMedium.Novel).seriesFacts())
        assertFalse(base == source(enabled = false).seriesFacts())
        assertFalse(base == source(rating = SourceContentRating.Mature).seriesFacts())
        assertFalse(base == source(override = SourceContentRating.Mature).seriesFacts())
    }
}
