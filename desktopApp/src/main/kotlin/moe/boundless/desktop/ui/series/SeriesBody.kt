package moe.boundless.desktop.ui.series

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import moe.boundless.core.common.ScreenError
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.feature.series.ChapterFilters
import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.ChapterSort
import moe.boundless.feature.series.ResumeAction
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesLibraryState
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.VolumesState
import kotlin.math.roundToInt

/** What a series page shows for the phase it is in. */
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
