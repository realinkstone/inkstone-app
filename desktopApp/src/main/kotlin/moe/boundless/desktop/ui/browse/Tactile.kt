package moe.boundless.desktop.ui.browse

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.theme.panel

private const val HOVER_WASH = 0.07f
private const val PRESS_WASH = 0.05f
private const val PRESS_SHRINK = 0.012f
private const val HOVER_MS = 120
private const val PRESS_MS = 80
private val FOCUS_RING = 2.dp

/**
 * A row, header or chip that takes a click, the way the Mac draws one: the wash under the pointer eases in and out over 120 ms (not
 * a blink), the row gives a hair under a press, the hand cursor shows, and a visible ring marks the keyboard focus. The wash and the
 * press are read while drawing, so a pointer crossing the list recomposes nothing but the row it is over. Reduce Visual Effects keeps
 * the wash and drops the motion.
 */
@Composable
internal fun Modifier.tactile(
    onClick: () -> Unit,
    shape: Shape,
    role: Role = Role.Button,
): Modifier {
    val panel = MaterialTheme.panel
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val pressed by source.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val reduced = rememberReduceMotion()
    val wash = animateFloatAsState(if (hovered) 1f else 0f, tween(if (reduced) 0 else HOVER_MS), label = "tactileWash")
    val press = animateFloatAsState(if (pressed) 1f else 0f, tween(if (reduced) 0 else PRESS_MS), label = "tactilePress")
    val ink = panel.text
    return this
        .graphicsLayer {
            val s = 1f - PRESS_SHRINK * press.value
            scaleX = s
            scaleY = s
        }.clip(shape)
        .drawBehind { drawRect(ink, alpha = HOVER_WASH * wash.value + PRESS_WASH * press.value) }
        .onFocusChanged { focused = it.hasFocus }
        .hoverable(source)
        .pointerHoverIcon(PointerIcon.Hand)
        .clickable(interactionSource = source, indication = null, role = role, onClick = onClick)
        .then(if (focused) Modifier.border(FOCUS_RING, panel.accent.tint, shape) else Modifier)
}
