package moe.boundless.ui.mint

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** One action behind a swiped row. [danger] paints it in the error tone. */
@Immutable
public class MintSwipeAction(
    public val label: String,
    public val danger: Boolean = false,
    public val run: () -> Unit,
)

/**
 * A row that slides left to show [actions] at its trailing edge, the last on the outside. A tap on an action runs it and closes the row;
 * the actions are also offered to accessibility. With no actions it is the plain row.
 */
@Composable
public fun MintSwipeRow(
    actions: List<MintSwipeAction>,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (actions.isEmpty()) {
        Box(modifier) { content() }
        return
    }
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reveal = with(density) { (SWIPE_ACTION_WIDTH * actions.size).toPx() }
    val offset = remember { Animatable(0f) }

    fun settle(open: Boolean) {
        scope.launch {
            val target = if (open) -reveal else 0f
            if (animate) offset.animateTo(target, tween(SETTLE_MS, easing = MintMotion.Ease)) else offset.snapTo(target)
        }
    }
    val drag =
        rememberDraggableState { delta ->
            scope.launch { offset.snapTo((offset.value + delta).coerceIn(-reveal, 0f)) }
        }
    Box(
        modifier.semantics {
            customActions =
                actions.map { action ->
                    CustomAccessibilityAction(action.label) {
                        action.run()
                        true
                    }
                }
        },
    ) {
        Row(Modifier.matchParentSize(), horizontalArrangement = Arrangement.End) {
            actions.forEach { action ->
                Box(
                    Modifier
                        .fillMaxHeight()
                        .widthIn(min = SWIPE_ACTION_WIDTH)
                        .background(if (action.danger) MintColors.Error else MintColors.Raised)
                        .clickable(role = Role.Button) {
                            settle(false)
                            action.run()
                        }.padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    MonoLabel(action.label, color = if (action.danger) MintColors.Bone else MintColors.Bone.copy(alpha = 0.9f))
                }
            }
        }
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .background(MintColors.Page)
                .draggable(
                    drag,
                    Orientation.Horizontal,
                    onDragStopped = { velocity ->
                        val open = velocity < -FLING_OPEN || (velocity <= FLING_OPEN && offset.value < -reveal / 2)
                        if (open && offset.value > -reveal) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        settle(open)
                    },
                ),
        ) { content() }
    }
}

private val SWIPE_ACTION_WIDTH = 84.dp
private const val SETTLE_MS = 260
private const val FLING_OPEN = 600f
