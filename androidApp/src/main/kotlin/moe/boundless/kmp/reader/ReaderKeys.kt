package moe.boundless.kmp.reader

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
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.KeyPress
import moe.boundless.feature.reader.rules.ReaderKey
import moe.boundless.feature.reader.rules.ReaderKind

/** One key event, reduced to what the mapping reads, so a JVM test needs no framework event. */
internal data class KeyInput(
    val key: Key,
    val down: Boolean,
    val repeat: Boolean = false,
    val shift: Boolean = false,
    val control: Boolean = false,
    /** Alt or Meta is held: a system shortcut, which the reader leaves alone. */
    val system: Boolean = false,
)

/** What the reader does with a key event: whether it takes it away from the system, and the event for the holder, if any. */
internal data class KeyReaction(
    val consumed: Boolean,
    val event: ReaderEvent.Key?,
) {
    /** Reaction constants. */
    companion object {
        /** The event is not the reader's. */
        val Ignored: KeyReaction = KeyReaction(consumed = false, event = null)
    }
}

/**
 * Hardware keys, volume keys included, as the reader reads them (design 5.9). The holder resolves a [KeyPress] against the settings
 * in force, so this only names the key. A key the Android reader never answers is left to the system, and the volume keys are taken
 * from it only while Volume Keys Turn Pages is on, so the system volume panel is untouched otherwise. Control stands for Command.
 */
internal object ReaderKeys {
    /** The press for a key, or null for a key the reader has no name for. */
    fun pressOf(
        key: Key,
        shift: Boolean = false,
        control: Boolean = false,
    ): KeyPress? = nameOf(key)?.let { KeyPress(key = it, shift = shift, command = control) }

    /** Whether the Android reader can answer [press]: the Mac only keys, and a Control chord that is not an arrow, are not its own. */
    fun answers(press: KeyPress): Boolean =
        when (press.key) {
            ReaderKey.Home, ReaderKey.End, ReaderKey.Plus, ReaderKey.Minus, ReaderKey.Zero, ReaderKey.W -> false
            ReaderKey.ArrowLeft, ReaderKey.ArrowRight, ReaderKey.ArrowUp, ReaderKey.ArrowDown -> true
            else -> !press.command
        }

    /** True for the two volume keys. */
    fun isVolume(press: KeyPress): Boolean = press.key == ReaderKey.VolumeUp || press.key == ReaderKey.VolumeDown

    /** Whether the volume keys turn pages in the settings of the reader on screen. */
    fun volumeOn(state: ReaderUiState): Boolean =
        when (state.kind) {
            ReaderKind.Comic -> state.comicSettings.volumeKeysPageTurn
            ReaderKind.Novel -> state.novelSettings.volumeKeysPageTurn
            null -> false
        }

    /**
     * What to do with [input]. [volumeOn] is the setting; [active] is false while a sheet covers the reader, whose own controls
     * then take the keys. The press and the release of a key the reader takes are both consumed, so the system sees neither; only a
     * press is sent, and a held volume key sends once.
     */
    fun react(
        input: KeyInput,
        volumeOn: Boolean,
        active: Boolean,
    ): KeyReaction {
        if (!active || input.system) return KeyReaction.Ignored
        val press = pressOf(input.key, input.shift, input.control) ?: return KeyReaction.Ignored
        if (!answers(press)) return KeyReaction.Ignored
        val volume = isVolume(press)
        if (volume && !volumeOn) return KeyReaction.Ignored
        val send = input.down && !(volume && input.repeat)
        return KeyReaction(consumed = true, event = if (send) ReaderEvent.Key(press) else null)
    }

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
            Key.VolumeUp -> ReaderKey.VolumeUp
            Key.VolumeDown -> ReaderKey.VolumeDown
            else -> null
        }
}

/** Reads the hardware keys under this node and sends the reader's own to [onEvent]. It sees an event only after the focused child has. */
internal fun Modifier.readerKeys(
    volumeOn: Boolean,
    active: Boolean,
    onEvent: (ReaderEvent) -> Unit,
): Modifier =
    onKeyEvent { event ->
        val reaction = ReaderKeys.react(event.toInput(), volumeOn, active)
        reaction.event?.let(onEvent)
        reaction.consumed
    }

private fun KeyEvent.toInput(): KeyInput =
    KeyInput(
        key = key,
        down = type == KeyEventType.KeyDown,
        repeat = nativeKeyEvent.repeatCount > 0,
        shift = isShiftPressed,
        control = isCtrlPressed,
        system = isAltPressed || isMetaPressed,
    )
