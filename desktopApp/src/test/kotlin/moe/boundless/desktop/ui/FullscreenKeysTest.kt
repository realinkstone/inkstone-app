package moe.boundless.desktop.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.desktop.platform.LocalWindowFrame
import moe.boundless.desktop.platform.WindowFrame
import java.awt.Frame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A window that only counts what was asked of it. */
internal class CountingFrame : WindowFrame {
    override var fullscreen: Boolean by mutableStateOf(false)

    override val parent: Frame? = null

    var toggles = 0

    override fun toggleFullscreen() {
        toggles++
        fullscreen = !fullscreen
    }

    override fun title(title: String?) = Unit
}

@OptIn(ExperimentalTestApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class FullscreenKeysTest {
    private fun press(
        keys: WindowKeys,
        key: Key,
    ) = keys.onKey(KeyEvent(key = key, type = KeyEventType.KeyDown))

    @Test
    fun `F11 on any page takes the whole screen and gives it back`() =
        runComposeUiTest {
            val keys = WindowKeys()
            val frame = CountingFrame()
            setContent {
                CompositionLocalProvider(
                    LocalShortcuts provides keys.bus,
                    LocalBackStack provides keys.back,
                    LocalWindowFrame provides frame,
                ) { FullscreenKeys() }
            }
            waitForIdle()

            assertTrue(press(keys, Key.F11), "the key is the window's")
            waitForIdle()
            assertTrue(frame.fullscreen)
            assertTrue(press(keys, Key.F11))
            waitForIdle()
            assertFalse(frame.fullscreen)
            assertEquals(2, frame.toggles)
        }

    @Test
    fun `escape gives the screen back only while it is taken`() =
        runComposeUiTest {
            val keys = WindowKeys()
            val frame = CountingFrame()
            setContent {
                CompositionLocalProvider(
                    LocalShortcuts provides keys.bus,
                    LocalBackStack provides keys.back,
                    LocalWindowFrame provides frame,
                ) { FullscreenKeys() }
            }
            waitForIdle()

            assertFalse(press(keys, Key.Escape), "in a window nothing is backed out of, so the key goes on to the field")
            assertEquals(0, frame.toggles)

            frame.toggleFullscreen()
            waitForIdle()
            assertTrue(press(keys, Key.Escape))
            waitForIdle()
            assertFalse(frame.fullscreen)
            assertEquals(2, frame.toggles)
        }

    @Test
    fun `what was opened after the screen was taken is closed before the screen is given back`() =
        runComposeUiTest {
            val keys = WindowKeys()
            val frame = CountingFrame()
            setContent {
                CompositionLocalProvider(
                    LocalShortcuts provides keys.bus,
                    LocalBackStack provides keys.back,
                    LocalWindowFrame provides frame,
                ) { FullscreenKeys() }
            }
            frame.toggleFullscreen()
            waitForIdle()
            var closed = 0
            keys.back.push { closed++ }

            assertTrue(press(keys, Key.Escape))
            assertEquals(1, closed)
            assertTrue(frame.fullscreen, "the sheet went first")
        }
}
