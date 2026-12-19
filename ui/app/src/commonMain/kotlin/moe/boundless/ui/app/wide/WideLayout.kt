package moe.boundless.ui.app.wide

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.ui.mint.MINT_DESKTOP_WIDE_DP

/** The room a desktop page keeps at each side on top of the row's own gutter, so the page starts 48dp from the edge. */
internal val WideSide: Dp = 30.dp

/** The widest a single row of a wide page gets: past it a toggle or a count would sit far from its label, so a page adds columns. */
internal const val WIDE_ROW_MAX_DP = 880

/** From this content width a wide page lays out three columns. */
private const val THREE_COLUMNS_DP = 1600

/**
 * How many columns a page [width] wide shows: one unless it is the desktop host and wide enough, then two, and three in a very wide
 * window. [desktop] is LocalMintDesktop, so a phone and a tablet always get one.
 */
internal fun wideColumns(
    width: Dp,
    desktop: Boolean,
): Int =
    when {
        !desktop || width < MINT_DESKTOP_WIDE_DP.dp -> 1
        width >= THREE_COLUMNS_DP.dp -> 3
        else -> 2
    }

/** [count] cells side by side in one lazy item, equal in width, top aligned; a short last line leaves its room empty. */
@Composable
internal fun WideCells(
    columns: Int,
    count: Int,
    modifier: Modifier = Modifier,
    cell: @Composable (Int) -> Unit,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        for (at in 0 until columns) {
            Row(Modifier.weight(1f)) { if (at < count) cell(at) }
        }
    }
}

internal fun Modifier.widePadding(wide: Boolean): Modifier = if (wide) padding(horizontal = WideSide) else this
