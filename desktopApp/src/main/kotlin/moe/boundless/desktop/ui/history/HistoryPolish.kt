package moe.boundless.desktop.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.Eyebrow
import moe.boundless.desktop.ui.common.FitLabel
import moe.boundless.kmp.ui.panel.glassFill
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.panel

private val STICKY_HEIGHT = 34.dp
private const val BADGE_FILL = 0.07f
private const val BADGE_LINE = 0.14f
private const val BADGE_INK = 0.86f

/**
 * The rules of the day that stays pinned at the top of the History list while its rows scroll under it. The list is one lazy grid
 * with a header cell for each day, so the pinned day is worked out from where the first visible cell sits among the headers. Pure,
 * so a test pins it.
 */
internal object StickyDays {
    /** The cell positions of the day headers, in order. */
    fun positions(items: List<HistoryListItem>): IntArray {
        val found = ArrayList<Int>()
        for ((index, item) in items.withIndex()) if (item is HistoryListItem.Header) found += index
        return found.toIntArray()
    }

    /** How many titles each day holds, by the key of its header. A day with no rows counts zero. */
    fun counts(items: List<HistoryListItem>): Map<String, Int> {
        val counts = LinkedHashMap<String, Int>()
        var current: String? = null
        for (item in items) {
            when (item) {
                is HistoryListItem.Header -> {
                    current = item.key
                    counts[item.key] = 0
                }

                is HistoryListItem.Entry -> {
                    current?.let { counts[it] = (counts[it] ?: 0) + 1 }
                }
            }
        }
        return counts
    }

    /**
     * The index (into [headers]) of the day to pin when the first cell on screen is [firstIndex], or -1 for none. A day pins once
     * its own header has gone off the top, and not while the header itself is the first cell, because it is then in view.
     */
    fun pinned(
        headers: IntArray,
        firstIndex: Int,
    ): Int {
        var found = -1
        for (i in headers.indices) {
            if (headers[i] <= firstIndex) found = i else break
        }
        return if (found >= 0 && headers[found] == firstIndex) -1 else found
    }

    /** How far to lift the pinned day (zero or less, in pixels) when the next header is at [nextTopPx] and the pinned one is [heightPx] tall. */
    fun push(
        nextTopPx: Float,
        heightPx: Float,
    ): Float = minOf(0f, nextTopPx - heightPx)
}

/** The header cell of a day: its caps label and, after it, how many titles the day holds in a small capsule. */
@Composable
internal fun DayHeader(
    label: String,
    count: Int,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Eyebrow(label)
        if (count > 0) CountBadge(count)
    }
}

/** The number of titles of a day, in a capsule. It is decoration for the eye: the label and the rows say the rest. */
@Composable
internal fun CountBadge(count: Int) {
    val theme = MaterialTheme.panel
    FitLabel(
        count.toString(),
        Modifier
            .padding(bottom = Dimens.eyebrowGap)
            .clearAndSetSemantics {}
            .background(theme.text.copy(alpha = BADGE_FILL), CircleShape)
            .border(1.dp, theme.text.copy(alpha = BADGE_LINE), CircleShape)
            .padding(horizontal = 9.dp, vertical = 2.dp),
        style = theme.typography.style(TextRole.Meta).copy(color = theme.text.copy(alpha = BADGE_INK)),
    )
}

/**
 * The pinned day: a glass capsule at the top of the list holding the day the rows under it belong to. The next day's header pushes
 * it up as it arrives, so one hands over to the other and they never overlap. It is drawn above the list, so the list's soft top edge
 * does not fade it, and it reads the scroll only while drawing.
 */
@Composable
internal fun StickyDay(
    grid: LazyGridState,
    items: List<HistoryListItem>,
    headers: IntArray,
    counts: Map<String, Int>,
    modifier: Modifier = Modifier,
) {
    val slot by remember(headers) { derivedStateOf { StickyDays.pinned(headers, grid.firstVisibleItemIndex) } }
    val header = if (slot >= 0) items.getOrNull(headers[slot]) as? HistoryListItem.Header else null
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
            .clearAndSetSemantics {}
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Eyebrow(header.label, Modifier.padding(top = Dimens.eyebrowGap))
            val count = counts[header.key] ?: 0
            if (count > 0) CountBadge(count)
        }
    }
}
