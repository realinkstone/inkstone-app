package moe.boundless.kmp.reader.wiring

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import moe.boundless.feature.reader.ReaderEvent
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderLifecycleBridgeTest {
    private val owner =
        object : LifecycleOwner {
            override val lifecycle: Lifecycle get() = registry
        }
    private val registry: LifecycleRegistry = LifecycleRegistry.createUnsafe(owner)
    private val sent = mutableListOf<ReaderEvent>()
    private val bridge = ReaderLifecycleBridge { sent += it }

    init {
        registry.addObserver(bridge)
    }

    @Test
    fun `starting and creating send nothing`() {
        registry.currentState = Lifecycle.State.STARTED

        assertEquals(emptyList<ReaderEvent>(), sent)
    }

    @Test
    fun `resume sends the start`() {
        registry.currentState = Lifecycle.State.RESUMED

        assertEquals(listOf<ReaderEvent>(ReaderEvent.ScreenStarted), sent)
    }

    @Test
    fun `a screen pushed over the reader stops the clock and coming back starts it again`() {
        registry.currentState = Lifecycle.State.RESUMED

        // The entry under a pushed page is paused at once and reaches created when the page has covered it.
        registry.currentState = Lifecycle.State.STARTED
        registry.currentState = Lifecycle.State.CREATED
        registry.currentState = Lifecycle.State.RESUMED

        assertEquals(listOf(ReaderEvent.ScreenStarted, ReaderEvent.ScreenStopped, ReaderEvent.ScreenStarted), sent)
    }

    @Test
    fun `pause is the stop and not the stop of the activity`() {
        registry.currentState = Lifecycle.State.RESUMED

        registry.currentState = Lifecycle.State.STARTED

        assertEquals(listOf(ReaderEvent.ScreenStarted, ReaderEvent.ScreenStopped), sent)
    }

    @Test
    fun `leaving the composition while resumed sends the stop once`() {
        registry.currentState = Lifecycle.State.RESUMED

        bridge.release()
        bridge.release()

        assertEquals(listOf(ReaderEvent.ScreenStarted, ReaderEvent.ScreenStopped), sent)
    }

    @Test
    fun `leaving the composition while paused sends nothing more`() {
        registry.currentState = Lifecycle.State.RESUMED
        registry.currentState = Lifecycle.State.STARTED
        sent.clear()

        bridge.release()

        assertEquals(emptyList<ReaderEvent>(), sent)
    }

    @Test
    fun `an observer added to a lifecycle that is already resumed starts at once`() {
        registry.currentState = Lifecycle.State.RESUMED
        val late = mutableListOf<ReaderEvent>()

        registry.addObserver(ReaderLifecycleBridge { late += it })

        assertEquals(listOf<ReaderEvent>(ReaderEvent.ScreenStarted), late)
    }
}
