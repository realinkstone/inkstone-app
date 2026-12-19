package moe.boundless.kmp.sources

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import moe.boundless.kmp.ui.adaptive.WindowWidthClass
import moe.boundless.kmp.ui.adaptive.rememberWindowWidthClass
import moe.boundless.kmp.ui.panel.FadingEdges
import moe.boundless.kmp.ui.panel.fadingEdges
import moe.boundless.kmp.ui.theme.Dimens

/**
 * The widest a list grows in a window of this class: from the expanded class (840 dp) it stops at the readable width and is
 * centered, below that it fills the window. [Dp.Unspecified] means no cap.
 */
internal fun readableMaxWidth(widthClass: WindowWidthClass): Dp =
    if (widthClass ==
        WindowWidthClass.Expanded
    ) {
        Dimens.readableMaxWidth
    } else {
        Dp.Unspecified
    }

/**
 * Centers a column of at most the readable width in an expanded window. [content] gets the modifier to put on its list, which
 * fills the space it is given up to the cap and ends in a soft fade at the bottom edge, so a page cut above the gesture area never
 * ends in a straight line through a row.
 */
@Composable
internal fun ReadableWidth(
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    val maxWidth = readableMaxWidth(rememberWindowWidthClass())
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        content(Modifier.widthIn(max = maxWidth).fillMaxSize().fadingEdges(bottomFade = FadingEdges.PAGE_FADE))
    }
}
