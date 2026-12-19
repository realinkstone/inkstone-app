package moe.boundless.kmp.series.page

import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import kotlin.test.Test
import kotlin.test.assertEquals

class SeriesBodyTest {
    private val header =
        SeriesHeader(
            title = "A Series",
            cover = null,
            coverBlurred = false,
            author = null,
            synopsis = null,
            tags = emptyList(),
            status = MangaStatus.Unknown,
            publisher = null,
            rating = null,
            communityRating = null,
            sourceName = "Alpha",
            medium = SourceMedium.Comics,
        )
    private val failure = ScreenError("Could not reach the server.", ErrorKind.Network)

    private fun row(id: String) = ChapterRow(id, "Chapter $id", id, null, null, null, false, null, false)

    // The page

    @Test
    fun `a page whose details are on their way is loading`() {
        assertEquals(SeriesBody.Loading, seriesBody(SeriesUiState(phase = SeriesPhase.Loading)))
    }

    @Test
    fun `details that failed with none kept are a full screen error`() {
        assertEquals(SeriesBody.Failed(failure), seriesBody(SeriesUiState(phase = SeriesPhase.Failed, error = failure)))
    }

    @Test
    fun `a failure without an error still fails and the screen words it`() {
        assertEquals(SeriesBody.Failed(null), seriesBody(SeriesUiState(phase = SeriesPhase.Failed)))
    }

    @Test
    fun `a title the content settings hide shows nothing of it`() {
        assertEquals(SeriesBody.Blocked, seriesBody(SeriesUiState(phase = SeriesPhase.Blocked)))
    }

    @Test
    fun `a source that is not available is its own screen`() {
        assertEquals(SeriesBody.SourceUnavailable, seriesBody(SeriesUiState(phase = SeriesPhase.SourceUnavailable)))
    }

    @Test
    fun `details on screen make the page ready whatever the chapters are doing`() {
        val loadingChapters = SeriesUiState(phase = SeriesPhase.Ready, header = header, chapters = ChapterListState(isLoading = true))
        assertEquals(SeriesBody.Ready(header), seriesBody(loadingChapters))
        val failedChapters = loadingChapters.copy(chapters = ChapterListState(error = failure))
        assertEquals(SeriesBody.Ready(header), seriesBody(failedChapters))
    }

    @Test
    fun `a ready page without a header cannot be drawn and reads as loading`() {
        assertEquals(SeriesBody.Loading, seriesBody(SeriesUiState(phase = SeriesPhase.Ready)))
    }

    // The chapter area

    @Test
    fun `rows win over everything else in the chapter area`() {
        val chapters = ChapterListState(rows = listOf(row("1")), total = 1, isLoading = true, error = failure)
        assertEquals(ChapterAreaBody.Rows, chapterAreaBody(chapters))
    }

    @Test
    fun `a chapter list that failed shows the error inside the area`() {
        assertEquals(ChapterAreaBody.Failed(failure), chapterAreaBody(ChapterListState(error = failure)))
    }

    @Test
    fun `a chapter list on its way shows progress`() {
        assertEquals(ChapterAreaBody.Loading, chapterAreaBody(ChapterListState(isLoading = true)))
    }

    @Test
    fun `a source that lists no chapters says so`() {
        assertEquals(ChapterAreaBody.NoChapters, chapterAreaBody(ChapterListState(total = 0)))
    }

    @Test
    fun `filters that match nothing say so and keep the total`() {
        assertEquals(ChapterAreaBody.NoMatch(30), chapterAreaBody(ChapterListState(total = 30)))
    }

    @Test
    fun `a failure with a filtered empty list is still the failure`() {
        assertEquals(ChapterAreaBody.Failed(failure), chapterAreaBody(ChapterListState(total = 30, error = failure)))
    }
}
