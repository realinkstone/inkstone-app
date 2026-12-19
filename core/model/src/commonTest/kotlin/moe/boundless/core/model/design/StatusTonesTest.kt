package moe.boundless.core.model.design

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceContentRating
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StatusTonesTest {
    private fun solid(rgb: Int): Int = (0xFF shl 24) or rgb

    @Test
    fun `the tones equal their Dart literals`() {
        assertEquals(solid(0x3DBE6C), StatusTones.SAFE_GREEN)
        assertEquals(solid(0xE8A33D), StatusTones.CAUTION_ORANGE)
        assertEquals(solid(0xF1595E), StatusTones.DANGER_RED)
        assertEquals(solid(0x4A90E2), StatusTones.COMPLETED_BLUE)
        assertEquals(solid(0x9AA0A6), StatusTones.UNKNOWN_RATING)
    }

    @Test
    fun `a source rating maps to green orange and red`() {
        assertEquals(StatusTones.SAFE_GREEN, StatusTones.ratingTone(SourceContentRating.Safe))
        assertEquals(StatusTones.CAUTION_ORANGE, StatusTones.ratingTone(SourceContentRating.Mature))
        assertEquals(StatusTones.DANGER_RED, StatusTones.ratingTone(SourceContentRating.Restricted))
    }

    @Test
    fun `a source rating has its word`() {
        assertEquals("Safe", StatusTones.ratingLabel(SourceContentRating.Safe))
        assertEquals("Mature", StatusTones.ratingLabel(SourceContentRating.Mature))
        assertEquals("Restricted", StatusTones.ratingLabel(SourceContentRating.Restricted))
    }

    @Test
    fun `a title rating maps to gray orange and red`() {
        assertEquals(StatusTones.UNKNOWN_RATING, StatusTones.contentRatingTone(ContentRating.Unknown))
        assertEquals(StatusTones.CAUTION_ORANGE, StatusTones.contentRatingTone(ContentRating.Mature))
        assertEquals(StatusTones.DANGER_RED, StatusTones.contentRatingTone(ContentRating.Restricted))
    }

    @Test
    fun `a status maps to green blue orange and red`() {
        assertEquals(StatusTones.SAFE_GREEN, StatusTones.statusTone(MangaStatus.Ongoing))
        assertEquals(StatusTones.COMPLETED_BLUE, StatusTones.statusTone(MangaStatus.Completed))
        assertEquals(StatusTones.CAUTION_ORANGE, StatusTones.statusTone(MangaStatus.Hiatus))
        assertEquals(StatusTones.DANGER_RED, StatusTones.statusTone(MangaStatus.Cancelled))
    }

    @Test
    fun `an unknown status has no tone and no word so it gets no badge`() {
        assertNull(StatusTones.statusTone(MangaStatus.Unknown))
        assertNull(StatusTones.statusLabel(MangaStatus.Unknown))
    }

    @Test
    fun `a status has its word`() {
        assertEquals("Ongoing", StatusTones.statusLabel(MangaStatus.Ongoing))
        assertEquals("Completed", StatusTones.statusLabel(MangaStatus.Completed))
        assertEquals("Hiatus", StatusTones.statusLabel(MangaStatus.Hiatus))
        assertEquals("Cancelled", StatusTones.statusLabel(MangaStatus.Cancelled))
    }

    @Test
    fun `every status the source engine can parse has a tone or is unknown`() {
        for (raw in listOf("Ongoing", "COMPLETE", "On Hiatus", "dropped", "nonsense")) {
            val status =
                moe.boundless.core.model
                    .parseMangaStatus(raw)
            assertEquals(status == MangaStatus.Unknown, StatusTones.statusTone(status) == null, raw)
        }
    }

    @Test
    fun `a rating pill fills at 14 percent`() {
        assertEquals(0.14, StatusTones.PILL_FILL_ALPHA)
        assertEquals(0x24, Argb.alpha(Argb.withAlpha(StatusTones.SAFE_GREEN, StatusTones.PILL_FILL_ALPHA)))
    }
}
