package moe.boundless.feature.series

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceMedium
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SeriesStateDefaultsTest {
    @Test
    fun `a fresh series page is loading with no notice and no request`() {
        val state = SeriesUiState()

        assertEquals(SeriesPhase.Loading, state.phase)
        assertNull(state.header)
        assertNull(state.error)
        assertNull(state.message)
        assertNull(state.navRequest)
    }

    @Test
    fun `a fresh chapter list is empty and sortable`() {
        val chapters = ChapterListState()

        assertTrue(chapters.rows.isEmpty())
        assertEquals(0, chapters.total)
        assertTrue(chapters.canSort)
    }

    @Test
    fun `the tracking card gets a chapter total only once the series has finished publishing`() {
        fun state(status: MangaStatus) =
            SeriesUiState(
                header = SeriesHeader("T", null, false, null, null, emptyList(), status, null, null, null, "Src", SourceMedium.Comics),
                chapters = ChapterListState(total = 120),
            )

        assertNull(state(MangaStatus.Ongoing).trackerTotal)
        assertNull(state(MangaStatus.Unknown).trackerTotal)
        assertEquals(120, state(MangaStatus.Completed).trackerTotal)
        assertNull(SeriesUiState(chapters = ChapterListState(total = 120)).trackerTotal)
    }
}
