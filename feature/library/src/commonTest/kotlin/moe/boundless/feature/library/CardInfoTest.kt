package moe.boundless.feature.library

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CardInfoTest {
    private fun card(
        status: MangaStatus = MangaStatus.Unknown,
        known: Int? = null,
        score: Double? = null,
    ) = LibraryCard(
        key = "k",
        series = SeriesRef("s", "m"),
        title = "T",
        sourceLabel = "S",
        cover = null,
        coverBlurred = false,
        status = status,
        rating = null,
        newChapters = 0,
        unreadChapters = 0,
        knownChapters = known,
        readChapters = 0,
        progressPermille = null,
        pinned = false,
        medium = null,
        trackerScore = score,
    )

    @Test
    fun `a title that is known by nothing has no line`() {
        assertNull(CardInfo.of(card()))
        assertNull(CardInfo.of(card(known = 0)))
    }

    @Test
    fun `each part shows when the library knows it`() {
        assertEquals(CardInfo(MangaStatus.Completed, 40, "8.5"), CardInfo.of(card(MangaStatus.Completed, 40, 8.5)))
        assertEquals(CardInfo(null, 12, null), CardInfo.of(card(known = 12)))
        assertEquals(CardInfo(MangaStatus.Ongoing, null, null), CardInfo.of(card(MangaStatus.Ongoing)))
        assertEquals(CardInfo(null, null, "7.0"), CardInfo.of(card(score = 7.0)))
    }

    @Test
    fun `the score has one decimal and always a dot`() {
        assertEquals("8.5", CardInfo.scoreText(8.5))
        assertEquals("10.0", CardInfo.scoreText(10.0))
        assertEquals("0.0", CardInfo.scoreText(0.0))
        assertEquals("9.0", CardInfo.scoreText(8.96))
        assertEquals("7.3", CardInfo.scoreText(7.25))
    }
}
