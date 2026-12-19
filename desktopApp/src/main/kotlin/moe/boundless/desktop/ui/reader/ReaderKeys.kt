package moe.boundless.desktop.ui.reader

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import moe.boundless.desktop.platform.HostOs
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.KeyPress
import moe.boundless.feature.reader.rules.ReaderKey

/** One key event, reduced to what the mapping reads, so a JVM test needs no framework event. */
internal data class KeyInput(
    val key: Key,
    val down: Boolean,
    val shift: Boolean = false,
    val control: Boolean = false,
    /** Alt or Meta is held: a system shortcut, which the reader leaves alone. */
    val system: Boolean = false,
)

/** What the reader does with a key event: whether it takes it away from the window, and the event for the holder, if any. */
internal data class KeyReaction(
    val consumed: Boolean,
    val event: ReaderEvent.Key?,
) {
    companion object {
        /** The event is not the reader's. */
        val Ignored: KeyReaction = KeyReaction(consumed = false, event = null)
    }
}

/**
 * The keys of the reader on Windows. The holder resolves a press against the settings in force (the keys of the Mac reader are the
 * desktop's: Home and End, Control with Plus, Minus and Zero, Control and W), so this only names the key. The volume keys are not the
 * reader's. A key the reader does not know is left to the window, and a held key repeats as the system repeats it.
 */
internal object ReaderKeys {
    /** The press for a key, or null for a key the reader has no name for. */
    fun pressOf(
        key: Key,
        shift: Boolean = false,
        control: Boolean = false,
    ): KeyPress? = nameOf(key)?.let { KeyPress(key = it, shift = shift, command = control) }

    /** What to do with [input]. [active] is false while a sheet covers the reader, whose own controls then take the keys. */
    fun react(
        input: KeyInput,
        active: Boolean,
    ): KeyReaction {
        if (!active || input.system) return KeyReaction.Ignored
        val press = pressOf(input.key, input.shift, input.control) ?: return KeyReaction.Ignored
        if (press.key == ReaderKey.VolumeUp || press.key == ReaderKey.VolumeDown) return KeyReaction.Ignored
        // A chord of Control with a key that has no meaning with it (Control and Space, say) is not the reader's.
        if (press.command && press.key !in CHORDS) return KeyReaction.Ignored
        return KeyReaction(consumed = true, event = if (input.down) ReaderEvent.Key(press) else null)
    }

    private val CHORDS: Set<ReaderKey> =
        setOf(
            ReaderKey.ArrowLeft,
            ReaderKey.ArrowRight,
            ReaderKey.ArrowUp,
            ReaderKey.ArrowDown,
            ReaderKey.Plus,
            ReaderKey.Minus,
            ReaderKey.Zero,
            ReaderKey.W,
        )

    private fun nameOf(key: Key): ReaderKey? =
        when (key) {
            Key.DirectionLeft -> ReaderKey.ArrowLeft
            Key.DirectionRight -> ReaderKey.ArrowRight
            Key.DirectionUp -> ReaderKey.ArrowUp
            Key.DirectionDown -> ReaderKey.ArrowDown
            Key.Spacebar -> ReaderKey.Space
            Key.PageUp -> ReaderKey.PageUp
            Key.PageDown -> ReaderKey.PageDown
            Key.MoveHome -> ReaderKey.Home
            Key.MoveEnd -> ReaderKey.End
            Key.Enter, Key.NumPadEnter -> ReaderKey.Enter
            Key.Escape -> ReaderKey.Escape
            Key.Plus, Key.NumPadAdd, Key.Equals -> ReaderKey.Plus
            Key.Minus, Key.NumPadSubtract -> ReaderKey.Minus
            Key.Zero, Key.NumPad0 -> ReaderKey.Zero
            Key.W -> ReaderKey.W
            else -> null
        }
}

/**
 * Reads the keys under this node and sends the reader's own to [onEvent]. F11 is not among them: it is the window's, taken once by
 * `FullscreenKeys`. It sees an event only after the focused child has, so a field in a sheet keeps its typing.
 */
internal fun Modifier.readerKeys(
    active: Boolean,
    onEvent: (ReaderEvent) -> Unit,
): Modifier =
    onKeyEvent { event ->
        val reaction = ReaderKeys.react(event.toInput(), active)
        reaction.event?.let(onEvent)
        reaction.consumed
    }

private fun KeyEvent.toInput(): KeyInput =
    KeyInput(
        key = key,
        down = type == KeyEventType.KeyDown,
        shift = isShiftPressed,
        control = HostOs.command(isCtrlPressed, isMetaPressed),
        // Command is the Mac's Control, so only Windows' Windows key is the system's.
        system = isAltPressed || (isMetaPressed && HostOs.current != HostOs.MacOs),
    )
