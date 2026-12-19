package moe.boundless.desktop.ui.history

import androidx.compose.foundation.lazy.LazyListState
import androidx.lifecycle.ViewModel

/**
 * The place in the list of the History tab, kept for as long as the window lives, so a tab that is left and opened again finds the
 * list where the reader left it. Main thread only.
 */
internal class HistoryScroll : ViewModel() {
    val list: LazyListState = LazyListState()
}

/** The tags tests find nodes by. Every one starts with `history_`. */
internal object HistoryTags {
    const val LIST = "history_list"

    fun row(key: String): String = "history_row_$key"
}
