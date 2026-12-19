package moe.boundless.feature.reader.rules

import moe.boundless.core.model.reader.HideSensitivity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The reading clock, the chrome countdown, the progress writer and the battery probe. */
class ReaderStateRulesTest {
    private var micros = 0L

    private fun ms(value: Long) {
        micros += value * 1000
    }

    private fun clock(busy: () -> Boolean = { false }) = ReadingClock(idleCapMillis = 180_000, nowMicros = { micros }, busy = busy)

    @Test
    fun `a clock counts the time between start and pause`() {
        val clock = clock()
        clock.start()
        ms(5_000)
        clock.pause()

        assertEquals(5_000L, clock.take())
        assertEquals(0L, clock.take())
    }

    @Test
    fun `idle time past the cap is not credited`() {
        val clock = clock()
        clock.start()
        ms(10 * 60 * 1000)
        clock.pause()

        assertEquals(180_000L, clock.take())
    }

    @Test
    fun `input moves the idle window forward`() {
        val clock = clock()
        clock.start()
        ms(170_000)
        clock.input()
        ms(170_000)
        clock.pause()

        assertEquals(340_000L, clock.take())
    }

    @Test
    fun `a reader that moves by itself is never idle`() {
        var auto = true
        val clock = clock(busy = { auto })
        clock.start()
        ms(600_000)
        clock.pause()
        auto = false

        assertEquals(600_000L, clock.take())
    }

    @Test
    fun `a running clock settles on take and discard drops what was counted`() {
        val clock = clock()
        clock.start()
        ms(2_000)
        assertEquals(2_000L, clock.take())
        ms(1_000)
        clock.discard()
        assertEquals(0L, clock.take())
        assertTrue(clock.running)
    }

    @Test
    fun `a fraction of a millisecond carries over to the next take`() {
        val clock = clock()
        clock.start()
        repeat(4) {
            micros += 600
            clock.input()
        }

        assertEquals(2L, clock.take())
        micros += 600
        clock.input()
        assertEquals(1L, clock.take())
    }

    @Test
    fun `chrome hides after the delay of its sensitivity and activity restarts it`() {
        val chrome = ChromeAutoHide(visible = true)
        chrome.show(0)

        assertEquals(30_000L, chrome.hideAt(HideSensitivity.Low))
        assertEquals(2_000L, chrome.hideAt(HideSensitivity.Highest))
        assertNull(chrome.hideAt(HideSensitivity.Lowest))

        chrome.activity(10_000)
        assertEquals(40_000L, chrome.hideAt(HideSensitivity.Low))
        assertFalse(chrome.hideIfDue(HideSensitivity.Low, 39_999))
        assertTrue(chrome.hideIfDue(HideSensitivity.Low, 40_000))
        assertFalse(chrome.visible)
        assertNull(chrome.hideAt(HideSensitivity.Low))
    }

    @Test
    fun `a sheet holds the countdown and a pointer at the edge keeps the chrome up`() {
        val chrome = ChromeAutoHide(visible = true)
        chrome.show(0)
        chrome.hold()
        chrome.hold()
        assertNull(chrome.hideAt(HideSensitivity.High))

        chrome.release(5_000)
        assertNull(chrome.hideAt(HideSensitivity.High))
        chrome.release(6_000)
        assertEquals(10_000L, chrome.hideAt(HideSensitivity.High))

        chrome.hoverEdge(true, 7_000)
        assertNull(chrome.hideAt(HideSensitivity.High))
        chrome.hoverEdge(false, 8_000)
        assertEquals(12_000L, chrome.hideAt(HideSensitivity.High))
    }

    @Test
    fun `a toggle shows or hides and restarts the countdown`() {
        val chrome = ChromeAutoHide(visible = true)

        chrome.toggle(1_000)
        assertFalse(chrome.visible)
        chrome.toggle(2_000)
        assertTrue(chrome.visible)
        assertEquals(32_000L, chrome.hideAt(HideSensitivity.Low))
    }

    @Test
    fun `the first move arms one write and further moves wait for it`() {
        val tracker = ProgressTracker()
        tracker.open("c1", seed = null)

        assertTrue(tracker.moved("c1", 0.10))
        assertFalse(tracker.moved("c1", 0.20))
        assertEquals(ProgressWrite("c1", 0.20, pushToAccount = true), tracker.due(1_000))
        assertTrue(tracker.moved("c1", 0.30))
    }

    @Test
    fun `a move of less than half a percent is not worth a write`() {
        val tracker = ProgressTracker()
        tracker.open("c1", null)
        tracker.moved("c1", 0.30)
        tracker.due(0)

        assertFalse(tracker.moved("c1", 0.302))
        assertTrue(tracker.moved("c1", 0.31))
    }

    @Test
    fun `an unlanded resume writes its seed and a real position replaces it`() {
        val tracker = ProgressTracker()
        tracker.open("c1", seed = 0.6)

        assertEquals(0.6, tracker.flush(0)?.fraction)
        tracker.moved("c1", 0.0)
        assertEquals(0.6, tracker.due(100)?.fraction)

        tracker.moved("c1", 0.62)
        assertEquals(0.62, tracker.due(200)?.fraction)
        tracker.moved("c1", 0.0)
        assertEquals(0.0, tracker.flush(300)?.fraction)
    }

    @Test
    fun `a landed seed stops being held`() {
        val tracker = ProgressTracker()
        tracker.open("c1", seed = 0.6)
        tracker.landed()
        tracker.moved("c1", 0.0)

        assertEquals(0.0, tracker.flush(0)?.fraction)
    }

    @Test
    fun `an account push is at most every forty five seconds while the reader keeps moving`() {
        val tracker = ProgressTracker()
        tracker.open("c1", null)
        tracker.moved("c1", 0.1)
        assertTrue(tracker.due(0)!!.pushToAccount)

        tracker.moved("c1", 0.2)
        assertFalse(tracker.due(10_000)!!.pushToAccount)
        tracker.moved("c1", 0.3)
        assertTrue(tracker.due(46_000)!!.pushToAccount)
        assertTrue(tracker.flush(46_500)!!.pushToAccount)
    }

    @Test
    fun `a stitched strip writes nothing until a chapter changes or the reader leaves`() {
        val tracker = ProgressTracker()
        tracker.open("c1", null)
        tracker.trustworthy = false

        assertFalse(tracker.moved("c1", 0.5))
        assertNull(tracker.due(0))
        assertNull(tracker.flush(0))
        assertEquals(ProgressWrite("c1", 1.0, true), tracker.finish("c1", 0))
    }

    @Test
    fun `finishing a chapter records one even over a held seed`() {
        val tracker = ProgressTracker()
        tracker.open("c1", seed = 0.4)

        assertEquals(1.0, tracker.finish("c1", 0).fraction)
        assertNotNull(tracker.flush(1))
    }

    @Test
    fun `another chapter is written even at the same fraction`() {
        val tracker = ProgressTracker()
        tracker.open("c1", null)
        tracker.moved("c1", 0.3)
        tracker.due(0)
        tracker.open("c2", null)

        assertTrue(tracker.moved("c2", 0.3))
    }

    @Test
    fun `the battery probe passes a good reading and tolerates two misses`() {
        val probe = BatteryProbe()

        assertEquals(BatteryReading(80), probe.record(BatteryReading(80), 0))
        assertNull(probe.record(null, 1))
        assertNull(probe.record(null, 2))
        assertFalse(probe.unavailable)
        assertEquals(BatteryReading(70, true), probe.record(BatteryReading(70, true), 3))
        assertNull(probe.record(null, 4))
        assertNull(probe.record(null, 5))
        assertFalse(probe.unavailable)
    }

    @Test
    fun `three misses in a row give up and one probe a while later can recover`() {
        val probe = BatteryProbe()
        repeat(3) { probe.record(null, 100) }

        assertTrue(probe.unavailable)
        assertFalse(probe.shouldRead(100 + 9 * 60 * 1000L))
        assertTrue(probe.shouldRead(100 + 10 * 60 * 1000L))
        assertEquals(BatteryReading(50), probe.record(BatteryReading(50), 100 + 10 * 60 * 1000L))
        assertFalse(probe.unavailable)
    }

    @Test
    fun `a failed probe waits a full interval again`() {
        val probe = BatteryProbe()
        repeat(3) { probe.record(null, 0) }
        val firstProbe = BatteryProbe.PROBE_EVERY_MILLIS
        probe.record(null, firstProbe)

        assertFalse(probe.shouldRead(firstProbe + 1))
        assertTrue(probe.shouldRead(2 * firstProbe))
    }
}
