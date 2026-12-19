package moe.boundless.core.model.library

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SourceMedium
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StoredNamesTest {
    @Test
    fun `a rating is stored as the lower case name the Flutter backup writes`() {
        assertEquals("unknown", StoredNames.of(ContentRating.Unknown))
        assertEquals("mature", StoredNames.of(ContentRating.Mature))
        assertEquals("restricted", StoredNames.of(ContentRating.Restricted))
        assertNull(StoredNames.of(null as ContentRating?))
    }

    @Test
    fun `every rating reads back from its stored text`() {
        for (rating in ContentRating.entries) {
            assertEquals(rating, StoredNames.ratingOf(StoredNames.of(rating)))
        }
    }

    @Test
    fun `a rating reads back ignoring case and an unknown text reads as no rating`() {
        assertEquals(ContentRating.Mature, StoredNames.ratingOf("Mature"))
        assertEquals(ContentRating.Restricted, StoredNames.ratingOf("RESTRICTED"))
        assertNull(StoredNames.ratingOf("adult"))
        assertNull(StoredNames.ratingOf(null))
    }

    @Test
    fun `a medium is stored as the text the Type filter compares`() {
        assertEquals("comics", StoredNames.of(SourceMedium.Comics))
        assertEquals("novel", StoredNames.of(SourceMedium.Novel))
        assertEquals("both", StoredNames.of(SourceMedium.Both))
        assertNull(StoredNames.of(null as SourceMedium?))
    }

    @Test
    fun `every medium reads back from its stored text`() {
        for (medium in SourceMedium.entries) {
            assertEquals(medium, StoredNames.mediumOf(StoredNames.of(medium)))
        }
        assertNull(StoredNames.mediumOf("audio"))
        assertNull(StoredNames.mediumOf(null))
    }
}
