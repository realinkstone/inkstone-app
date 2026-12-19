package moe.boundless.kmp.reader.novel

import moe.boundless.feature.reader.ReaderEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The report throttle: once per frame at most, at once for a place, a page or an extent, after 50 ms for the scroll offset alone. */
class NovelViewportReporterTest {
    private class Harness {
        var now = 1_000L
        val sent = mutableListOf<ReaderEvent.NovelViewport>()
        private val tasks = mutableListOf<Pair<Long, () -> Unit>>()
        val armed: Int get() = tasks.size
        val reporter =
            NovelViewportReporter(
                nowMillis = { now },
                postDelayed = { delay, action -> tasks += (now + delay) to action },
                send = { sent += it },
            )

        fun advance(millis: Long) {
            now += millis
            val due = tasks.filter { it.first <= now }
            tasks.removeAll(due)
            due.forEach { it.second() }
        }
    }

    private fun viewport(
        paragraph: Int = 0,
        offset: Int = 0,
        fraction: Double = 0.0,
        page: Int = -1,
        pageCount: Int = 0,
        extent: Double = 4000.0,
        scroll: Double = 0.0,
    ) = ReaderEvent.NovelViewport(paragraph, offset, fraction, page, pageCount, extent, scroll)

    @Test
    fun `the first layout of a text that fits reports once`() {
        val h = Harness()
        h.reporter.offer(viewport(extent = 0.0))
        assertEquals(1, h.sent.size)
        h.reporter.offer(viewport(extent = 0.0))
        assertEquals(1, h.sent.size)
    }

    @Test
    fun `a one page chapter reports once and again when it is paginated differently`() {
        val h = Harness()
        h.reporter.offer(viewport(page = 0, pageCount = 1, extent = 0.0))
        h.reporter.offer(viewport(page = 0, pageCount = 1, extent = 0.0))
        h.reporter.offer(viewport(page = 0, pageCount = 2, extent = 0.0))
        assertEquals(2, h.sent.size)
    }

    @Test
    fun `a new extent after a layout pass is sent at once`() {
        val h = Harness()
        h.reporter.offer(viewport(extent = 4000.0))
        h.reporter.offer(viewport(extent = 5200.0))
        assertEquals(2, h.sent.size)
    }

    @Test
    fun `a scroll offset that moves alone waits for the interval`() {
        val h = Harness()
        h.reporter.offer(viewport(scroll = 0.0))
        h.now += 10
        h.reporter.offer(viewport(scroll = 50.0, fraction = 0.01))
        assertEquals(1, h.sent.size)
        assertEquals(1, h.armed)
        h.advance(40)
        assertEquals(2, h.sent.size)
        assertEquals(50.0, h.sent.last().scrollOffset)
    }

    @Test
    fun `a scroll offset after the interval is sent at once`() {
        val h = Harness()
        h.reporter.offer(viewport(scroll = 0.0))
        h.now += 50
        h.reporter.offer(viewport(scroll = 120.0, fraction = 0.03))
        assertEquals(2, h.sent.size)
        assertEquals(0, h.armed)
    }

    @Test
    fun `a scroll that comes to rest sends its last offset`() {
        val h = Harness()
        h.reporter.offer(viewport(scroll = 0.0))
        h.now += 5
        h.reporter.offer(viewport(scroll = 33.0, fraction = 0.01), settled = true)
        assertEquals(2, h.sent.size)
        assertEquals(33.0, h.sent.last().scrollOffset)
    }

    @Test
    fun `the newest offset is the one that is sent and one task is armed`() {
        val h = Harness()
        h.reporter.offer(viewport(scroll = 0.0))
        h.now += 5
        h.reporter.offer(viewport(scroll = 20.0))
        h.now += 5
        h.reporter.offer(viewport(scroll = 80.0))
        assertEquals(1, h.armed)
        h.advance(60)
        assertEquals(2, h.sent.size)
        assertEquals(80.0, h.sent.last().scrollOffset)
    }

    @Test
    fun `another place or page is sent at once`() {
        val h = Harness()
        h.reporter.offer(viewport(paragraph = 0, offset = 0, page = 0, pageCount = 9, extent = 0.0))
        h.reporter.offer(viewport(paragraph = 0, offset = 12, page = 0, pageCount = 9, extent = 0.0))
        h.reporter.offer(viewport(paragraph = 1, offset = 0, page = 1, pageCount = 9, extent = 0.0))
        assertEquals(3, h.sent.size)
    }

    @Test
    fun `an offset that comes back to what was sent drops the held report`() {
        val h = Harness()
        h.reporter.offer(viewport(scroll = 0.0))
        h.now += 5
        h.reporter.offer(viewport(scroll = 30.0))
        h.now += 5
        h.reporter.offer(viewport(scroll = 0.0))
        h.advance(100)
        assertEquals(1, h.sent.size)
    }

    @Test
    fun `a reset makes the next report the first of its chapter`() {
        val h = Harness()
        h.reporter.offer(viewport())
        h.reporter.reset()
        assertNull(h.reporter.lastSent)
        h.reporter.offer(viewport())
        assertEquals(2, h.sent.size)
    }
}
