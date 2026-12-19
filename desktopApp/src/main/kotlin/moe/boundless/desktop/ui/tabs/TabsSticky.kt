package moe.boundless.desktop.ui.tabs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.Eyebrow
import moe.boundless.desktop.ui.history.StickyDays
import moe.boundless.kmp.ui.panel.glassFill
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.panel

/** Where the headers of a list stand, so the one to pin is worked out from the first cell on screen. Pure, so a test pins it. */
internal object StickyTabHeaders {
    /** The cell positions of the headers, in order. A list with no header (a feed that is not grouped by date) has none. */
    fun positions(items: List<TabListItem>): IntArray {
        val found = ArrayList<Int>()
        for ((index, item) in items.withIndex()) if (item is TabListItem.Header) found += index
        return found.toIntArray()
    }
}

private val STICKY_HEIGHT = 34.dp

/**
 * The pinned header: a glass capsule at the top of the list holding the heading the rows under it belong to, as the History list pins
 * its day. The next header pushes it up as it arrives, so one hands over to the other and they never overlap. It is drawn above the
 * list, so the soft top edge of the list does not fade it, and it reads the scroll only while drawing and when the pinned header changes.
 */
@Composable
internal fun StickyTabHeader(
    grid: LazyGridState,
    items: List<TabListItem>,
    headers: IntArray,
    modifier: Modifier = Modifier,
) {
    val slot by remember(headers) { derivedStateOf { StickyDays.pinned(headers, grid.firstVisibleItemIndex) } }
    val header = if (slot >= 0) items.getOrNull(headers[slot]) as? TabListItem.Header else null
    if (header == null) return
    val theme = MaterialTheme.panel
    Box(
        modifier
            .height(STICKY_HEIGHT)
            .graphicsLayer {
                val next = headers.getOrNull(slot + 1)
                if (next != null) {
                    val top =
                        grid.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == next }
                            ?.offset
                            ?.y
                    if (top != null) translationY = StickyDays.push(top.toFloat(), size.height)
                }
            }.glassFill(theme, PanelRadius.Pill, neutral = true)
            .testTag(TabTags.STICKY)
            .clearAndSetSemantics {}
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Eyebrow(header.label, Modifier.padding(top = Dimens.eyebrowGap))
    }
}
