package moe.boundless.kmp.series.copies

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.copies.ChapterScope
import moe.boundless.feature.series.copies.SeriesCopiesDestination
import moe.boundless.feature.series.copies.SeriesCopiesEvent
import moe.boundless.feature.series.copies.SeriesCopiesRequest
import moe.boundless.feature.series.copies.SeriesCopiesUiState
import moe.boundless.feature.series.copies.SeriesCopiesViewModel
import moe.boundless.kmp.ui.components.NavRequestEffect
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private const val LOCAL_SOURCE = "local"

/** The copies of the title and what the reader does with them, as the series page draws them. */
@Immutable
internal class SeriesCopiesUi(
    val state: SeriesCopiesUiState,
    val onEvent: (SeriesCopiesEvent) -> Unit,
) {
    /** The chapter list shows the rows of every source: chosen, and still a title with a copy that opens. */
    val merged: Boolean get() = state.canMerge && state.scope == ChapterScope.AllSources
}

/** The copies of the page's title, or null where there are none to ask for (a local file, a title not yet named). */
internal val LocalSeriesCopies = compositionLocalOf<SeriesCopiesUi?> { null }

/**
 * Makes the shared [SeriesCopiesViewModel] for the page once its title is known, keyed by the series and the title, and performs
 * its navigation: another copy replaces the page through [onOpenSeries], a chapter opens in the reader through [onOpenChapter].
 * A file the reader imported has no other source, so it gets nothing.
 */
@Composable
internal fun rememberSeriesCopies(
    series: SeriesRef,
    header: SeriesHeader?,
    onOpenSeries: (SeriesRef) -> Unit,
    onOpenChapter: (ChapterRef) -> Unit,
): SeriesCopiesUi? {
    val title = header?.title
    if (header == null || title.isNullOrBlank() || series.sourceId == LOCAL_SOURCE) return null
    val novel =
        when (header.medium) {
            SourceMedium.Novel -> true
            SourceMedium.Comics -> false
            SourceMedium.Both, SourceMedium.Video -> null
        }
    val model =
        koinViewModel<SeriesCopiesViewModel>(
            key = "copies-$series-$title",
            parameters = { parametersOf(SeriesCopiesRequest(series, title, novel)) },
        )
    val state by model.state.collectAsStateWithLifecycle()
    val onEvent: (SeriesCopiesEvent) -> Unit = remember(model) { model::onEvent }
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { _ -> onEvent(SeriesCopiesEvent.NavHandled) },
        perform = { destination ->
            when (destination) {
                is SeriesCopiesDestination.OpenSeries -> onOpenSeries(destination.series)
                is SeriesCopiesDestination.OpenChapter -> onOpenChapter(destination.chapter)
            }
        },
    )
    return remember(state, onEvent) { SeriesCopiesUi(state, onEvent) }
}
