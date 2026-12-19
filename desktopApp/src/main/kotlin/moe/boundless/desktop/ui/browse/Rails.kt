package moe.boundless.desktop.ui.browse

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.boundless.desktop.ui.RoundButton

private const val STEP_OF_VIEWPORT = 0.8f
private val ARROW_INSET = 4.dp

/**
 * A scrolling row of lazy items with the arrows a desktop rail needs: a mouse wheel scrolls the page and not the rail, so while the
 * pointer is over the rail an arrow at each end that can still scroll moves it by most of a screen. Shift with the wheel and a
 * trackpad swipe move it too. [content] is the lazy items.
 */
@Composable
internal fun HorizontalRail(
    spacing: Dp,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    content: LazyListScope.() -> Unit,
) {
    RailArrows(state, modifier) {
        LazyRow(
            state = state,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = verticalAlignment,
            content = content,
        )
    }
}

/** Puts the arrows over [content], a lazy row driven by [state], while the pointer is over it. */
@Composable
internal fun RailArrows(
    state: LazyListState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val scope = rememberCoroutineScope()
    Box(modifier.hoverable(hover)) {
        content()
        if (hovered && state.canScrollBackward) {
            RoundButton(
                Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                BrowseText.SCROLL_BACK,
                { scope.launch { state.animateScrollBy(-state.step()) } },
                Modifier.align(Alignment.CenterStart).padding(start = ARROW_INSET),
            )
        }
        if (hovered && state.canScrollForward) {
            RoundButton(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                BrowseText.SCROLL_ON,
                { scope.launch { state.animateScrollBy(state.step()) } },
                Modifier.align(Alignment.CenterEnd).padding(end = ARROW_INSET),
            )
        }
    }
}

private fun LazyListState.step(): Float = layoutInfo.viewportSize.width * STEP_OF_VIEWPORT
