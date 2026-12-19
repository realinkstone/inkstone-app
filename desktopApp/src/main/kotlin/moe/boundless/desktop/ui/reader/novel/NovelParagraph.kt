package moe.boundless.desktop.ui.reader.novel

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import moe.boundless.feature.reader.ReaderEvent
import kotlin.math.max
import kotlin.math.min

/**
 * The selection of the text, inside one paragraph. Every change goes to the holder as a `Selection` event, which is what Highlight
 * and Add Note act on; a selection that is cleared sends the paragraph -1.
 */
@Stable
internal class NovelSelection(
    private val send: (ReaderEvent) -> Unit,
) {
    var range: NovelSelectionRange? by mutableStateOf(null)
        private set

    fun select(next: NovelSelectionRange?) {
        if (next == range) return
        range = next
        send(if (next == null) ReaderEvent.Selection(-1, 0, 0) else ReaderEvent.Selection(next.paragraph, next.start, next.end))
    }

    fun clear() = select(null)
}

/**
 * One paragraph, or the lines of it that a page shows ([start] to [end]). A drag over it selects the characters under the pointer, a
 * double click selects the word, a click clears the selection and is reported through [onTap] at its place in the window.
 */
@Composable
internal fun ProseParagraph(
    paragraph: Int,
    text: String,
    decorations: List<Deco>,
    style: TextStyle,
    selection: NovelSelection,
    onTap: (Offset) -> Unit,
    modifier: Modifier = Modifier,
    start: Int = 0,
    end: Int = text.length,
) {
    val annotated = remember(text, decorations, start, end) { decorated(text, decorations).subSequence(start, end) }
    var layout: TextLayoutResult? by remember { mutableStateOf(null) }
    val latestTap by rememberUpdatedState(onTap)
    var coordinates: LayoutCoordinates? by remember { mutableStateOf(null) }
    val base = start
    BasicText(
        text = annotated,
        style = style,
        onTextLayout = { layout = it },
        modifier =
            modifier
                .onGloballyPositioned { coordinates = it }
                .pointerHoverIcon(PointerIcon.Text)
                .pointerInput(paragraph, base) {
                    detectTapGestures(
                        onTap = { at ->
                            selection.clear()
                            latestTap(coordinates?.localToWindow(at) ?: at)
                        },
                        onDoubleTap = { at ->
                            val result = layout ?: return@detectTapGestures
                            val word: TextRange = result.getWordBoundary(result.getOffsetForPosition(at))
                            selection.select(NovelSelectionRange(paragraph, base + word.start, base + word.end))
                        },
                    )
                }.pointerInput(paragraph, base) {
                    var anchor = 0
                    detectDragGestures(
                        onDragStart = { at: Offset -> anchor = layout?.getOffsetForPosition(at) ?: 0 },
                        onDrag = { change, _ ->
                            val result = layout ?: return@detectDragGestures
                            val head = result.getOffsetForPosition(change.position)
                            selection.select(NovelSelectionRange(paragraph, base + min(anchor, head), base + max(anchor, head)))
                        },
                    )
                },
    )
}
