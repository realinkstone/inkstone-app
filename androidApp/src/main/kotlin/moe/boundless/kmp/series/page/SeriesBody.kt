package moe.boundless.kmp.series.page

import moe.boundless.core.common.ScreenError
import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState

/** What a series page shows for the phase it is in (design sections 5.6 and 11). */
internal sealed interface SeriesBody {
    /** The details are on their way. */
    data object Loading : SeriesBody

    /** The details failed and none were kept: the error with Retry. A null error gets a generic message. */
    data class Failed(
        val error: ScreenError?,
    ) : SeriesBody

    /** The content rules hide this title. Nothing of it is shown. */
    data object Blocked : SeriesBody

    /** The source is not installed, is switched off or is locked. */
    data object SourceUnavailable : SeriesBody

    /** The details are on screen, whatever the chapter list is doing. */
    data class Ready(
        val header: SeriesHeader,
    ) : SeriesBody
}

/** The body for [state]. A ready page without a header cannot be drawn, so it reads as loading. */
internal fun seriesBody(state: SeriesUiState): SeriesBody {
    val header = state.header
    return when (state.phase) {
        SeriesPhase.Loading -> SeriesBody.Loading
        SeriesPhase.Failed -> SeriesBody.Failed(state.error)
        SeriesPhase.Blocked -> SeriesBody.Blocked
        SeriesPhase.SourceUnavailable -> SeriesBody.SourceUnavailable
        SeriesPhase.Ready -> if (header == null) SeriesBody.Loading else SeriesBody.Ready(header)
    }
}

/** What the chapter area shows under the Chapters header. It has its own states so a slow list never hides the title. */
internal sealed interface ChapterAreaBody {
    /** The list is on its way and nothing is shown yet. */
    data object Loading : ChapterAreaBody

    /** The list failed: the error inside the area, with Retry. The page above stays. */
    data class Failed(
        val error: ScreenError,
    ) : ChapterAreaBody

    /** The source lists no chapters. */
    data object NoChapters : ChapterAreaBody

    /** Chapters exist ([total]) and the search, the group or the switches match none of them. */
    data class NoMatch(
        val total: Int,
    ) : ChapterAreaBody

    /** The rows. */
    data object Rows : ChapterAreaBody
}

/** The chapter area for [chapters]. Rows that are held win over a failure, so a refresh that failed never blanks the list. */
internal fun chapterAreaBody(chapters: ChapterListState): ChapterAreaBody {
    val error = chapters.error
    return when {
        chapters.rows.isNotEmpty() -> ChapterAreaBody.Rows
        error != null -> ChapterAreaBody.Failed(error)
        chapters.isLoading -> ChapterAreaBody.Loading
        chapters.total == 0 -> ChapterAreaBody.NoChapters
        else -> ChapterAreaBody.NoMatch(chapters.total)
    }
}
