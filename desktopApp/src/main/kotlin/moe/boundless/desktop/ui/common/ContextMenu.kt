package moe.boundless.desktop.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import moe.boundless.desktop.ui.BackHandler
import moe.boundless.kmp.ui.panel.PanelDropdownMenu
import kotlin.math.roundToInt

/** One line of a context menu. A line that cannot be used now still shows, dimmed, so the menu keeps its shape. */
internal class MenuEntry(
    val label: String,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * A right click on [content] opens a menu of [entries] at the pointer, in the look of the app. The list is asked for only when the
 * menu opens, so a long list of rows builds nothing until one is used. Escape and a click elsewhere close it.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ContextMenuArea(
    entries: () -> List<MenuEntry>,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    var anchor by remember { mutableStateOf<IntOffset?>(null) }
    var height by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    Box(
        modifier
            .onSizeChanged { height = it.height }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press && event.button == PointerButton.Secondary) {
                            val press = event.changes.first()
                            anchor = IntOffset(press.position.x.roundToInt(), press.position.y.roundToInt())
                            press.consume()
                        }
                    }
                }
            },
    ) {
        content()
        val at = anchor
        // Escape closes the menu, not the page under it.
        BackHandler(enabled = at != null) { anchor = null }
        if (at != null) {
            // The menu hangs from the bottom left corner of this box, so it is lifted by the height to start where the pointer is.
            val offset = with(density) { DpOffset(at.x.toDp(), (at.y - height).toDp()) }
            PanelDropdownMenu(expanded = true, onDismissRequest = { anchor = null }, offset = offset) {
                for (entry in entries()) {
                    DropdownMenuItem(
                        text = { Text(entry.label) },
                        enabled = entry.enabled,
                        onClick = {
                            anchor = null
                            entry.onClick()
                        },
                    )
                }
            }
        }
    }
}

/** The dropdown of a menu button: the same [entries] as the right click menu of the row it belongs to. */
@Composable
internal fun EntryDropdown(
    expanded: Boolean,
    onDismiss: () -> Unit,
    entries: List<MenuEntry>,
) {
    // Escape closes the menu, not the page under it.
    BackHandler(enabled = expanded, onBack = onDismiss)
    PanelDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        for (entry in entries) {
            DropdownMenuItem(
                text = { Text(entry.label) },
                enabled = entry.enabled,
                onClick = {
                    onDismiss()
                    entry.onClick()
                },
            )
        }
    }
}
