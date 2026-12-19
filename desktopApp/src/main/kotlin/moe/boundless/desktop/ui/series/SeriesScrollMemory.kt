package moe.boundless.desktop.ui.series

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.lifecycle.ViewModel
import moe.boundless.ui.app.series.SeriesPageMemory

/**
 * The places in the lists of a title's page, kept with the title so a page that is covered by the reader and shown again finds them
 * where they were. Main thread only.
 */
internal class SeriesScrollMemory : ViewModel() {
    val info: LazyListState = LazyListState()
    val grid: LazyGridState = LazyGridState()
    val page: SeriesPageMemory = SeriesPageMemory()
}
