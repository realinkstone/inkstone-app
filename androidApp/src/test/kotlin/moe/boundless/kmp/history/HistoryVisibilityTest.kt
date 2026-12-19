package moe.boundless.kmp.history

import moe.boundless.feature.history.HistoryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HistoryVisibilityTest {
    private val sent = mutableListOf<HistoryEvent>()
    private val visibility = HistoryVisibility { sent.add(it) }

    @Test
    fun `becoming visible sends one started event`() {
        visibility.start()
        assertEquals(listOf<HistoryEvent>(HistoryEvent.ScreenStarted), sent)
    }

    @Test
    fun `stopping after a start sends one stopped event`() {
        visibility.start()
        visibility.stop()
        assertEquals(listOf(HistoryEvent.ScreenStarted, HistoryEvent.ScreenStopped), sent)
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
        assertEquals(listOf(HistoryEvent.ScreenStarted, HistoryEvent.ScreenStopped, HistoryEvent.ScreenStarted), sent)
    }
}
