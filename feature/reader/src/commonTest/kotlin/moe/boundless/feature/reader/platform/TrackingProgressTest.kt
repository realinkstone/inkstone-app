package moe.boundless.feature.reader.platform

import moe.boundless.core.model.MangaStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TrackingProgressTest {
    @Test
    fun `the last listed chapter of a running series is no total so the tracker stays Reading`() {
        assertNull(TrackingProgress.total(120, MangaStatus.Ongoing))
        assertNull(TrackingProgress.total(120, null))
        assertNull(TrackingProgress.total(120, MangaStatus.Hiatus))
    }

    @Test
    fun `a finished series gives its listed chapters as the total`() {
        assertEquals(120, TrackingProgress.total(120, MangaStatus.Completed))
        assertNull(TrackingProgress.total(0, MangaStatus.Completed))
    }
}
