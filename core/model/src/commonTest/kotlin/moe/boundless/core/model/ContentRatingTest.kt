package moe.boundless.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ContentRatingTest {
    @Test
    fun `eighteen and over is restricted`() {
        assertEquals(ContentRating.Restricted, contentRatingFromMinimumAge(18.0))
        assertEquals(ContentRating.Restricted, contentRatingFromMinimumAge(21.0))
    }

    @Test
    fun `sixteen and seventeen are mature`() {
        assertEquals(ContentRating.Mature, contentRatingFromMinimumAge(16.0))
        assertEquals(ContentRating.Mature, contentRatingFromMinimumAge(17.5))
    }

    @Test
    fun `a lower age or no age is no rating at all`() {
        assertNull(contentRatingFromMinimumAge(15.0))
        assertNull(contentRatingFromMinimumAge(null))
    }
}
