package moe.boundless.kmp.ui.components

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.kmp.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class BadgesTest {
    @Test
    fun `an unknown rating has no badge`() {
        assertNull(ContentRating.Unknown.badgeStyle())
    }

    @Test
    fun `mature is orange and restricted is red`() {
        val mature = assertNotNull(ContentRating.Mature.badgeStyle())
        val restricted = assertNotNull(ContentRating.Restricted.badgeStyle())
        assertEquals(R.string.common_rating_mature, mature.label)
        assertEquals(BadgeColors.caution, mature.color)
        assertEquals(R.string.common_rating_restricted, restricted.label)
        assertEquals(BadgeColors.danger, restricted.color)
    }

    @Test
    fun `an unknown status has no badge and every other status has one`() {
        assertNull(MangaStatus.Unknown.badgeStyle())
        for (status in MangaStatus.entries - MangaStatus.Unknown) {
            assertNotNull(status.badgeStyle(), "badge for $status")
        }
    }

    @Test
    fun `statuses use the traffic light colors`() {
        assertEquals(BadgeColors.safe, MangaStatus.Ongoing.badgeStyle()?.color)
        assertEquals(BadgeColors.completed, MangaStatus.Completed.badgeStyle()?.color)
        assertEquals(BadgeColors.caution, MangaStatus.Hiatus.badgeStyle()?.color)
        assertEquals(BadgeColors.danger, MangaStatus.Cancelled.badgeStyle()?.color)
    }

    @Test
    fun `each status says its own word`() {
        val labels = (MangaStatus.entries - MangaStatus.Unknown).map { it.badgeStyle()?.label }
        assertEquals(
            listOf(
                R.string.common_status_ongoing,
                R.string.common_status_completed,
                R.string.common_status_hiatus,
                R.string.common_status_cancelled,
            ),
            labels,
        )
    }
}
