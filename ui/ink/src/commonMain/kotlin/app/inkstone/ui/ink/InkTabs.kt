package app.inkstone.ui.ink

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One tab of [InkTabs]: its name and, when there is one, how many things it holds. */
public data class InkTabItem(
    val label: String,
    val count: Int? = null,
)

/**
 * Tabs as the website draws them: words on the page over a hairline, the chosen one in ink with a seal line under it that slides
 * from tab to tab, and a small count beside a name that turns seal when its tab is chosen. For the parts of a page; a choice
 * among filters is [InkPillTabs].
 */
@Composable
public fun InkTabs(
    items: List<InkTabItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = InkSpace.Gutter - TAB_SIDE),
) {
    val c = Ink.colors
    // Where each tab sits in the row, so the line can travel to the chosen one.
    val spans = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val span = spans[selected]
    val start by animateFloatAsState(span?.first ?: 0f, InkMotion.standard(), label = "tabStart")
    val width by animateFloatAsState(span?.second ?: 0f, InkMotion.standard(), label = "tabWidth")
    val scroll = rememberScrollState()
    Box(
        modifier.fillMaxWidth().drawBehind {
            val line = 1.dp.toPx()
            drawRect(c.hairline, Offset(0f, size.height - line), Size(size.width, line))
        },
    ) {
        Row(
            Modifier
                .horizontalScroll(scroll)
                .padding(contentPadding)
                .drawBehind {
                    if (span != null) {
                        // The line sits on the hairline, inside the words' own sides.
                        val thick = INDICATOR.toPx()
                        val inset = TAB_SIDE.toPx()
                        drawRect(c.seal, Offset(start + inset, size.height - thick), Size((width - inset * 2).coerceAtLeast(0f), thick))
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items.forEachIndexed { index, item ->
                val on = index == selected
                val words by animateColorAsState(if (on) c.ink else c.muted, InkMotion.standard(), label = "tabWords")
                Row(
                    Modifier
                        .onPlaced { spans[index] = it.positionInParent().x to it.size.width.toFloat() }
                        .height(TAB_HEIGHT)
                        .inkClickable(role = Role.Tab, scale = 0.97f) { onSelect(index) }
                        .semantics { this.selected = on }
                        .padding(horizontal = TAB_SIDE),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    BasicText(
                        item.label,
                        style =
                            InkText.action().copy(
                                color = words,
                                fontSize = 15.sp,
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                        maxLines = 1,
                    )
                    item.count?.let { count ->
                        val fill by animateColorAsState(if (on) c.wash else c.tile, InkMotion.standard(), label = "tabCountFill")
                        val figure by animateColorAsState(if (on) c.seal else c.muted, InkMotion.standard(), label = "tabCount")
                        BasicText(
                            count.toString(),
                            Modifier
                                .clip(InkShapes.Pill)
                                .background(fill)
                                .padding(horizontal = 7.dp, vertical = 1.dp),
                            style = InkText.action().copy(color = figure, fontSize = 11.sp, lineHeight = 16.sp),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

private val TAB_HEIGHT = 48.dp
private val TAB_SIDE = 12.dp
private val INDICATOR = 2.dp
