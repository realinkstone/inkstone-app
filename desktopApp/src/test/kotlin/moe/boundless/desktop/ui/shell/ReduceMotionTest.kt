package moe.boundless.desktop.ui.shell

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.kmp.navigation.rememberReduceMotion
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Reduce Motion is one switch: [LocalReduceMotion], which the window provides and every screen reads, through the kit's shim or directly. */
@OptIn(ExperimentalTestApi::class)
class ReduceMotionTest {
    @Test
    fun `the kit shim is false where the window provides nothing`() {
        runComposeUiTest {
            var shim = true
            setContent { shim = rememberReduceMotion() }
            waitForIdle()
            assertFalse(shim)
        }
    }

    @Test
    fun `the kit shim follows LocalReduceMotion as it changes`() {
        runComposeUiTest {
            var reduce by mutableStateOf(false)
            var shim = false
            var direct = false
            setContent {
                CompositionLocalProvider(LocalReduceMotion provides reduce) {
                    shim = rememberReduceMotion()
                    direct = LocalReduceMotion.current
                }
            }
            waitForIdle()
            assertFalse(shim)
            reduce = true
            waitForIdle()
            assertTrue(shim, "the shim must turn on with the switch")
            assertEquals(direct, shim)
            reduce = false
            waitForIdle()
            assertFalse(shim, "and off again with it")
        }
    }

    @Test
    fun `a nested provider is what the shim reads`() {
        runComposeUiTest {
            var outer = false
            var inner = true
            setContent {
                CompositionLocalProvider(LocalReduceMotion provides true) {
                    outer = rememberReduceMotion()
                    CompositionLocalProvider(LocalReduceMotion provides false) { inner = rememberReduceMotion() }
                }
            }
            waitForIdle()
            assertTrue(outer)
            assertFalse(inner)
        }
    }

    @Test
    fun `no screen reads the look or the system for motion on its own`() {
        val root = File("src/main/kotlin/moe/boundless/desktop")
        assertTrue(root.isDirectory, "the test runs in the desktopApp folder, found ${root.absolutePath}")
        // The window's DesktopRoot joins the look setting and the Windows switch once and provides the result; Motion.kt reads Windows.
        val providers = setOf("DesktopRoot.kt", "Motion.kt")
        val readsItsOwn =
            root
                .walkTopDown()
                .filter { it.isFile && it.extension == "kt" && it.name !in providers }
                .filter { file ->
                    val text = file.readText()
                    OWN_SOURCES.any { it in text }
                }.map { it.name }
                .toList()
        assertEquals(emptyList(), readsItsOwn, "these decide on their own whether to hold still; read LocalReduceMotion instead")
    }

    private companion object {
        val OWN_SOURCES = listOf("effectsReduced", "systemReduced", "animationsEnabled", "SPI_GETCLIENTAREAANIMATION")
    }
}
