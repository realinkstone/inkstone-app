package moe.boundless.desktop.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.boundless.kmp.ui.theme.panel

private const val QUIET_ALPHA = 0.16f
private const val HOVER_ALPHA = 0.42f
private const val HOVER_FADE_MILLIS = 250

/** The thin scrollbar of the app: a quiet pill in the text color that firms up when the pointer is over it. */
@Composable
internal fun themedScrollbarStyle(): ScrollbarStyle {
    val panel = MaterialTheme.panel
    return remember(panel) {
        ScrollbarStyle(
            minimalHeight = 28.dp,
            thickness = 6.dp,
            shape = RoundedCornerShape(3.dp),
            hoverDurationMillis = HOVER_FADE_MILLIS,
            unhoverColor = panel.text.copy(alpha = QUIET_ALPHA),
            hoverColor = panel.text.copy(alpha = HOVER_ALPHA),
        )
    }
}

/** The scrollbar of a lazy list. Put it in a box beside the list, aligned to the end. */
@Composable
internal fun ListScrollbar(
    state: LazyListState,
    modifier: Modifier = Modifier,
) {
    VerticalScrollbar(rememberScrollbarAdapter(state), modifier.fillMaxHeight(), style = themedScrollbarStyle())
}

/** The scrollbar of a lazy grid. */
@Composable
internal fun GridScrollbar(
    state: LazyGridState,
    modifier: Modifier = Modifier,
) {
    VerticalScrollbar(rememberScrollbarAdapter(state), modifier.fillMaxHeight(), style = themedScrollbarStyle())
}

/** The scrollbar of a plain scrolling column. */
@Composable
internal fun ColumnScrollbar(
    state: ScrollState,
    modifier: Modifier = Modifier,
) {
    VerticalScrollbar(rememberScrollbarAdapter(state), modifier.fillMaxHeight(), style = themedScrollbarStyle())
}
