package moe.boundless.ui.app.library

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import moe.boundless.ui.mint.LocalMintAccent

/** What a key press asks of the Library: the keys a file manager has taught, over the covers. */
internal sealed interface LibraryKey {
    /** Ctrl or Cmd with A: pick every title that is loaded. */
    data object SelectAll : LibraryKey

    /** Delete: take the picked titles out of the library, after a question. */
    data object Remove : LibraryKey

    /** An arrow: move to the cover that way. */
    data class Move(
        val direction: FocusDirection,
    ) : LibraryKey
}

internal object LibraryKeys {
    /**
     * The Library key of a press, or null for a press that is none. Only the press counts, and an arrow with a modifier is left to the
     * window. Ctrl with Alt is AltGr on some layouts, which types characters: never a Library key.
     */
    fun of(
        key: Key,
        down: Boolean,
        ctrl: Boolean,
        meta: Boolean,
        alt: Boolean,
    ): LibraryKey? {
        if (!down || (ctrl && alt)) return null
        val command = ctrl || meta
        val plain = !command && !alt
        return when {
            command && !alt && key == Key.A -> LibraryKey.SelectAll
            plain && key == Key.Delete -> LibraryKey.Remove
            plain && key == Key.DirectionRight -> LibraryKey.Move(FocusDirection.Right)
            plain && key == Key.DirectionLeft -> LibraryKey.Move(FocusDirection.Left)
            plain && key == Key.DirectionDown -> LibraryKey.Move(FocusDirection.Down)
            plain && key == Key.DirectionUp -> LibraryKey.Move(FocusDirection.Up)
            else -> null
        }
    }
}

internal fun KeyEvent.libraryKey(): LibraryKey? =
    LibraryKeys.of(key, type == KeyEventType.KeyDown, isCtrlPressed, isMetaPressed, isAltPressed)

/** The key of the box of [count] boxes that holds [at], or null. The boxes are read in place so a pointer move allocates nothing. */
internal fun hitKey(
    count: Int,
    key: (Int) -> Any?,
    offset: (Int) -> IntOffset,
    size: (Int) -> IntSize,
    at: Offset,
): Any? {
    for (i in 0 until count) {
        val o = offset(i)
        val s = size(i)
        if (at.x >= o.x && at.x < o.x + s.width && at.y >= o.y && at.y < o.y + s.height) return key(i)
    }
    return null
}

/** The key of the card of the grid under [at], or null over a gap or an item that is not a card (the rail, the footer). */
internal fun LazyGridState.cardAt(at: Offset): String? {
    val items = layoutInfo.visibleItemsInfo
    return hitKey(items.size, { items[it].key }, { items[it].offset }, { items[it].size }, at) as? String
}

/** The key of the card of the list under [at], or null over a gap or an item that is not a card (the rail, the footer). */
internal fun LazyListState.cardAt(at: Offset): String? {
    val items = layoutInfo.visibleItemsInfo
    val hit = hitKey(items.size, { items[it].key }, { IntOffset(0, items[it].offset) }, { IntSize(Int.MAX_VALUE / 2, items[it].size) }, at)
    return hit as? String
}

/**
 * Press on a title and drag across the others to pick them, as a file manager does: the first title decides whether the drag picks or
 * unpicks, and each title is changed once. It watches before the covers do and takes the pointer only once it has moved, so a plain
 * click still opens a title. A wheel step moves nothing, so scrolling is left alone. Only the primary button counts. A host with a
 * mouse turns it on; a touch screen has the long press instead.
 */
internal fun Modifier.dragSelect(
    cardAt: (Offset) -> String?,
    isSelected: (String) -> Boolean,
    onPick: (String) -> Unit,
): Modifier =
    pointerInput(Unit) {
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            val first = cardAt(down.position) ?: return@awaitEachGesture
            val picking = !isSelected(first)
            val handled = HashSet<String>()
            var dragging = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.changedToUp() || !change.pressed) break
                if (!dragging && (change.position - down.position).getDistance() > slop) {
                    dragging = true
                    handled += first
                    if (isSelected(first) != picking) onPick(first)
                }
                if (dragging) {
                    change.consume()
                    val key = cardAt(change.position)
                    if (key != null && handled.add(key) && isSelected(key) != picking) onPick(key)
                }
            }
        }
    }

/**
 * For a cell that takes the keyboard: [focus] can ask for it, and while the cell has it a 2 dp rule in the accent frames it. It goes
 * before the cell's own click, which is what takes the focus.
 */
@Composable
internal fun Modifier.focusRing(focus: FocusRequester?): Modifier {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalMintAccent.current
    return this
        .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
        .onFocusChanged { focused = it.isFocused }
        .then(if (focused) Modifier.border(2.dp, accent) else Modifier)
}
