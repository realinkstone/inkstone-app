package moe.boundless.kmp.reader.wiring

import androidx.compose.ui.input.key.Key
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.KeyPress
import moe.boundless.feature.reader.rules.ReaderKey
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.kmp.reader.KeyInput
import moe.boundless.kmp.reader.KeyReaction
import moe.boundless.kmp.reader.ReaderKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderKeysTest {
    private fun down(
        key: Key,
        shift: Boolean = false,
        control: Boolean = false,
        repeat: Boolean = false,
    ) = KeyInput(key = key, down = true, repeat = repeat, shift = shift, control = control)

    @Test
    fun `every key of the reader has a name`() {
        val table =
            mapOf(
                Key.DirectionLeft to ReaderKey.ArrowLeft,
                Key.DirectionRight to ReaderKey.ArrowRight,
                Key.DirectionUp to ReaderKey.ArrowUp,
                Key.DirectionDown to ReaderKey.ArrowDown,
                Key.Spacebar to ReaderKey.Space,
                Key.PageUp to ReaderKey.PageUp,
                Key.PageDown to ReaderKey.PageDown,
                Key.MoveHome to ReaderKey.Home,
                Key.MoveEnd to ReaderKey.End,
                Key.Enter to ReaderKey.Enter,
                Key.NumPadEnter to ReaderKey.Enter,
                Key.Escape to ReaderKey.Escape,
                Key.Plus to ReaderKey.Plus,
                Key.NumPadAdd to ReaderKey.Plus,
                Key.Equals to ReaderKey.Plus,
                Key.Minus to ReaderKey.Minus,
                Key.NumPadSubtract to ReaderKey.Minus,
                Key.Zero to ReaderKey.Zero,
                Key.NumPad0 to ReaderKey.Zero,
                Key.W to ReaderKey.W,
                Key.VolumeUp to ReaderKey.VolumeUp,
                Key.VolumeDown to ReaderKey.VolumeDown,
            )

        for ((key, expected) in table) {
            assertEquals(KeyPress(expected), ReaderKeys.pressOf(key), key.toString())
        }
        assertEquals(ReaderKey.entries.toSet(), table.values.toSet())
    }

    @Test
    fun `a key the reader does not know has no press`() {
        assertNull(ReaderKeys.pressOf(Key.A))
        assertNull(ReaderKeys.pressOf(Key.Tab))
        assertNull(ReaderKeys.pressOf(Key.Backspace))
    }

    @Test
    fun `shift and control travel with the press and control stands for command`() {
        assertEquals(KeyPress(ReaderKey.Space, shift = true), ReaderKeys.pressOf(Key.Spacebar, shift = true))
        assertEquals(KeyPress(ReaderKey.ArrowRight, command = true), ReaderKeys.pressOf(Key.DirectionRight, control = true))
    }

    @Test
    fun `the keys of the Android reader are consumed and sent`() {
        val keys =
            listOf(
                Key.DirectionLeft,
                Key.DirectionRight,
                Key.DirectionUp,
                Key.DirectionDown,
                Key.Spacebar,
                Key.PageUp,
                Key.PageDown,
                Key.Enter,
                Key.Escape,
            )

        for (key in keys) {
            val reaction = ReaderKeys.react(down(key), volumeOn = false, active = true)
            assertTrue(reaction.consumed, key.toString())
            assertEquals(ReaderEvent.Key(ReaderKeys.pressOf(key)!!), reaction.event, key.toString())
        }
    }

    @Test
    fun `the Mac only keys are left to the system`() {
        val keys = listOf(Key.MoveHome, Key.MoveEnd, Key.Plus, Key.Minus, Key.Zero, Key.W)

        for (key in keys) {
            assertEquals(KeyReaction.Ignored, ReaderKeys.react(down(key), volumeOn = true, active = true), key.toString())
            assertEquals(KeyReaction.Ignored, ReaderKeys.react(down(key, control = true), volumeOn = true, active = true), key.toString())
        }
    }

    @Test
    fun `control with an arrow is the chapter chord and with any other key is not the reader's`() {
        val arrow = ReaderKeys.react(down(Key.DirectionRight, control = true), volumeOn = false, active = true)

        assertTrue(arrow.consumed)
        assertEquals(ReaderEvent.Key(KeyPress(ReaderKey.ArrowRight, command = true)), arrow.event)
        assertEquals(KeyReaction.Ignored, ReaderKeys.react(down(Key.Spacebar, control = true), volumeOn = false, active = true))
        assertEquals(KeyReaction.Ignored, ReaderKeys.react(down(Key.Escape, control = true), volumeOn = false, active = true))
    }

    @Test
    fun `shift and space is a press with shift`() {
        val reaction = ReaderKeys.react(down(Key.Spacebar, shift = true), volumeOn = false, active = true)

        assertEquals(ReaderEvent.Key(KeyPress(ReaderKey.Space, shift = true)), reaction.event)
    }

    @Test
    fun `the volume keys are consumed only while the setting is on`() {
        for (key in listOf(Key.VolumeUp, Key.VolumeDown)) {
            assertEquals(KeyReaction.Ignored, ReaderKeys.react(down(key), volumeOn = false, active = true), key.toString())
            val on = ReaderKeys.react(down(key), volumeOn = true, active = true)
            assertTrue(on.consumed, key.toString())
            assertEquals(ReaderEvent.Key(ReaderKeys.pressOf(key)!!), on.event, key.toString())
        }
    }

    @Test
    fun `with the setting off the release of a volume key is the system's too`() {
        val up = KeyInput(Key.VolumeDown, down = false)

        assertEquals(KeyReaction.Ignored, ReaderKeys.react(up, volumeOn = false, active = true))
    }

    @Test
    fun `with the setting on the release of a volume key is consumed and sends nothing`() {
        val up = KeyInput(Key.VolumeDown, down = false)

        assertEquals(KeyReaction(consumed = true, event = null), ReaderKeys.react(up, volumeOn = true, active = true))
    }

    @Test
    fun `a held volume key turns one page and is still consumed`() {
        val held = ReaderKeys.react(down(Key.VolumeDown, repeat = true), volumeOn = true, active = true)

        assertEquals(KeyReaction(consumed = true, event = null), held)
    }

    @Test
    fun `a held arrow key repeats like a keyboard`() {
        val held = ReaderKeys.react(down(Key.DirectionRight, repeat = true), volumeOn = false, active = true)

        assertEquals(ReaderEvent.Key(KeyPress(ReaderKey.ArrowRight)), held.event)
    }

    @Test
    fun `the release of an arrow is consumed and sends nothing`() {
        val release = ReaderKeys.react(KeyInput(Key.DirectionRight, down = false), volumeOn = false, active = true)

        assertEquals(KeyReaction(consumed = true, event = null), release)
    }

    @Test
    fun `while a sheet covers the reader no key is taken, volume keys included`() {
        for (key in listOf(Key.DirectionRight, Key.Spacebar, Key.Escape, Key.VolumeDown)) {
            assertEquals(KeyReaction.Ignored, ReaderKeys.react(down(key), volumeOn = true, active = false), key.toString())
        }
    }

    @Test
    fun `alt and meta chords are system shortcuts`() {
        val altLeft = KeyInput(Key.DirectionLeft, down = true, system = true)

        assertEquals(KeyReaction.Ignored, ReaderKeys.react(altLeft, volumeOn = true, active = true))
    }

    @Test
    fun `the volume setting is read from the reader on screen`() {
        val comic = ComicReaderSettings(volumeKeysPageTurn = true)
        val novel = NovelReaderSettings(volumeKeysPageTurn = true)

        assertTrue(ReaderKeys.volumeOn(ReaderUiState(kind = ReaderKind.Comic, comicSettings = comic)))
        assertFalse(ReaderKeys.volumeOn(ReaderUiState(kind = ReaderKind.Comic, novelSettings = novel)))
        assertTrue(ReaderKeys.volumeOn(ReaderUiState(kind = ReaderKind.Novel, novelSettings = novel)))
        assertFalse(ReaderKeys.volumeOn(ReaderUiState(kind = ReaderKind.Novel, comicSettings = comic)))
    }

    @Test
    fun `before the kind is known the volume keys stay with the system`() {
        val both =
            ReaderUiState(
                comicSettings = ComicReaderSettings(volumeKeysPageTurn = true),
                novelSettings = NovelReaderSettings(volumeKeysPageTurn = true),
            )

        assertFalse(ReaderKeys.volumeOn(both))
    }

    @Test
    fun `only the volume keys are volume`() {
        assertTrue(ReaderKeys.isVolume(KeyPress(ReaderKey.VolumeUp)))
        assertTrue(ReaderKeys.isVolume(KeyPress(ReaderKey.VolumeDown)))
        assertFalse(ReaderKeys.isVolume(KeyPress(ReaderKey.PageDown)))
    }
}
