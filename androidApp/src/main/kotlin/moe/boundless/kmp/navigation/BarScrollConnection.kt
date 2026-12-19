package moe.boundless.kmp.navigation

import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

/**
 * Feeds the vertical scrolls under the tab scaffold to a [BarScrollTracker]: what the list consumed and what it could not take.
 * It only watches, so it never takes any of the scroll. A scroll that is not vertical has no y and is ignored. [active] says whether
 * hiding is on right now, and [onMove] gets each change of the bar.
 */
@Stable
internal class BarScrollConnection(
    private val tracker: BarScrollTracker,
    private val active: () -> Boolean,
    private val onMove: (BarMove) -> Unit,
) : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        tracker.onScroll(active(), consumed.y, available.y)?.let(onMove)
        return Offset.Zero
    }
}
