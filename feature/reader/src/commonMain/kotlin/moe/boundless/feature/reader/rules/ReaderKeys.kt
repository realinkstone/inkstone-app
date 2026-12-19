package moe.boundless.feature.reader.rules

import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.resolveKeyForward

/** The keys a reader answers to, named for what they are, not for a platform's key code. */
public enum class ReaderKey {
    ArrowLeft,
    ArrowRight,
    ArrowUp,
    ArrowDown,
    Space,
    PageUp,
    PageDown,
    Home,
    End,
    Enter,
    Escape,
    Plus,
    Minus,
    Zero,
    W,
    VolumeUp,
    VolumeDown,
}

/** A key press. [command] is Command on Apple and Control on every other platform. */
public data class KeyPress(
    val key: ReaderKey,
    val shift: Boolean = false,
    val command: Boolean = false,
)

/** What a key press does. The views map it onto their own mechanics, the holder never moves a scroll view. */
public sealed interface KeyAction {
    /** One page forward, or one viewport in a long strip, crossing the chapter boundary where the mode does. */
    public data object NextPage : KeyAction

    /** One page back. */
    public data object PreviousPage : KeyAction

    /** The next chapter. */
    public data object NextChapter : KeyAction

    /** The previous chapter. */
    public data object PreviousChapter : KeyAction

    /** Shows or hides the controls. */
    public data object ToggleControls : KeyAction

    /** Leaves the reader. */
    public data object Close : KeyAction

    /** Mac only: zoom a paged page in, or widen a long strip column. */
    public data object ZoomIn : KeyAction

    /** Mac only: zoom a paged page out, or narrow a long strip column. */
    public data object ZoomOut : KeyAction

    /** Mac only: back to 1x, or the full column. */
    public data object ResetZoom : KeyAction

    /** Mac only: the first page of the chapter. */
    public data object FirstPage : KeyAction

    /** Mac only: the last page of the chapter. */
    public data object LastPage : KeyAction

    /** Mac only, long strip: a short step down. */
    public data object LineNext : KeyAction

    /** Mac only, long strip: a short step up. */
    public data object LinePrevious : KeyAction

    /** Android volume keys in a long strip: scroll [percent] of the viewport, forward or back. */
    public data class ScrollViewport(
        val forward: Boolean,
        val percent: Int,
    ) : KeyAction
}

/**
 * Hardware keyboard and volume key reading, resolved once per press from the reader's settings (ported from
 * `reader_keyboard_shortcuts.dart`). Arrows, Space or Shift+Space and Page Down or Page Up turn pages; Command (Control) plus an
 * arrow changes chapter; Enter toggles the controls; Escape closes. On a Mac also Command Plus, Minus and 0, Command W, Home,
 * End, and Up and Down by a line in a long strip. [invert] flips every key, volume keys included; [followReadingDirection] makes
 * the left and right arrows mean physical left and right in a right to left layout.
 */
public class ReaderKeyMap(
    private val mac: Boolean,
    private val mode: ComicReadingMode?,
    private val followReadingDirection: Boolean,
    private val invert: Boolean,
    private val volumeKeysPageTurn: Boolean = false,
    private val volumeScrollPercent: Int = DEFAULT_VOLUME_PERCENT,
) {
    private val rtl: Boolean get() = mode == ComicReadingMode.PagedRtl
    private val longStrip: Boolean get() = mode?.isLongStrip == true

    private fun forward(
        logical: Boolean,
        horizontal: Boolean = false,
    ): Boolean = resolveKeyForward(logical, horizontal, rtl, followReadingDirection, invert)

    private fun page(
        logical: Boolean,
        horizontal: Boolean = false,
    ): KeyAction = if (forward(logical, horizontal)) KeyAction.NextPage else KeyAction.PreviousPage

    private fun chapter(
        logical: Boolean,
        horizontal: Boolean = false,
    ): KeyAction = if (forward(logical, horizontal)) KeyAction.NextChapter else KeyAction.PreviousChapter

    private fun line(logical: Boolean): KeyAction? =
        if (mac && longStrip) {
            if (forward(logical)) KeyAction.LineNext else KeyAction.LinePrevious
        } else {
            null
        }

    /** The action of [press], or null when the reader does not answer to it. */
    public fun actionFor(press: KeyPress): KeyAction? {
        if (press.command) return commandAction(press)
        return when (press.key) {
            ReaderKey.ArrowRight -> page(true, horizontal = true)
            ReaderKey.ArrowLeft -> page(false, horizontal = true)
            ReaderKey.ArrowDown -> line(true) ?: page(true)
            ReaderKey.ArrowUp -> line(false) ?: page(false)
            ReaderKey.Space -> page(!press.shift)
            ReaderKey.PageDown -> page(true)
            ReaderKey.PageUp -> page(false)
            ReaderKey.Enter -> KeyAction.ToggleControls
            ReaderKey.Escape -> KeyAction.Close
            ReaderKey.Home -> if (mac) KeyAction.FirstPage else null
            ReaderKey.End -> if (mac) KeyAction.LastPage else null
            ReaderKey.VolumeDown -> volume(true)
            ReaderKey.VolumeUp -> volume(false)
            else -> null
        }
    }

    private fun volume(logicalForward: Boolean): KeyAction? {
        if (!volumeKeysPageTurn) return null
        val forward = forward(logicalForward)
        return if (longStrip) {
            KeyAction.ScrollViewport(forward, volumeScrollPercent)
        } else if (forward) {
            KeyAction.NextPage
        } else {
            KeyAction.PreviousPage
        }
    }

    private fun commandAction(press: KeyPress): KeyAction? =
        when (press.key) {
            ReaderKey.ArrowRight -> chapter(true, horizontal = true)
            ReaderKey.ArrowLeft -> chapter(false, horizontal = true)
            ReaderKey.ArrowDown -> chapter(true)
            ReaderKey.ArrowUp -> chapter(false)
            ReaderKey.Plus -> if (mac) KeyAction.ZoomIn else null
            ReaderKey.Minus -> if (mac) KeyAction.ZoomOut else null
            ReaderKey.Zero -> if (mac) KeyAction.ResetZoom else null
            ReaderKey.W -> if (mac) KeyAction.Close else null
            else -> null
        }

    /** The default share of the viewport a volume key scrolls. */
    public companion object {
        /** Percent of the viewport. */
        public const val DEFAULT_VOLUME_PERCENT: Int = 90
    }
}
