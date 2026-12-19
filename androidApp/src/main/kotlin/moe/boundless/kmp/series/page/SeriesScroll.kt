package moe.boundless.kmp.series.page

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember

/**
 * The two scroll states of a series page, hoisted above the choice of layout so they outlive it: the details and the chapters. A
 * phone shows them as two pages of the tab dock and a wide window as two panes, so one state serves both and a fold or an unfold
 * keeps the reader's place in each.
 */
@Stable
internal class SeriesScroll(
    val info: LazyListState,
    val chapters: LazyListState,
)

/** The hoisted scroll states of a series page. They are saved with the screen, as `rememberLazyListState` is. */
@Composable
internal fun rememberSeriesScroll(): SeriesScroll {
    val info = rememberLazyListState()
    val chapters = rememberLazyListState()
    return remember(info, chapters) { SeriesScroll(info, chapters) }
}
