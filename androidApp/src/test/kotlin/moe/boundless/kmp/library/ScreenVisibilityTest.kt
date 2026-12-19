package moe.boundless.kmp.library

import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScreenVisibilityTest {
    private val sent = mutableListOf<LibraryEvent>()
    private val visibility = ScreenVisibility { sent.add(it) }

    @Test
    fun `becoming visible sends one started event`() {
        visibility.start()
        assertEquals(listOf<LibraryEvent>(LibraryEvent.ScreenStarted), sent)
    }

    @Test
    fun `stopping after a start sends one stopped event`() {
        visibility.start()
        visibility.stop()
        assertEquals(listOf(LibraryEvent.ScreenStarted, LibraryEvent.ScreenStopped), sent)
    }

    @Test
    fun `a repeated start sends nothing more`() {
        visibility.start()
        visibility.start()
        assertEquals(1, sent.size)
    }

    @Test
    fun `a stop that was never started sends nothing`() {
        visibility.stop()
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `a repeated stop sends nothing more`() {
        visibility.start()
        visibility.stop()
        visibility.stop()
        assertEquals(2, sent.size)
    }

    @Test
    fun `starting again after a stop sends a new started event`() {
        visibility.start()
        visibility.stop()
        visibility.start()
        assertEquals(listOf(LibraryEvent.ScreenStarted, LibraryEvent.ScreenStopped, LibraryEvent.ScreenStarted), sent)
    }
}
