package moe.boundless.desktop.ui.reader.comic

import moe.boundless.feature.reader.ReaderEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ViewportReporterTest {
    private class Harness {
        var now = 1_000L
        val sent = mutableListOf<ReaderEvent.ComicViewport>()
        private val tasks = mutableListOf<Pair<Long, () -> Unit>>()
        val armed: Int get() = tasks.size
        val reporter =
            ViewportReporter(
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
        chapterId: String = "c1",
        page: Int = 0,
        extent: Double = 4000.0,
        offset: Double = 0.0,
        decoded: Boolean = false,
    ) = ReaderEvent.ComicViewport(chapterId, page, cell = 0, cellCount = 0, extent = extent, offset = offset, lastPageDecoded = decoded)

    @Test
    fun `the first layout of a chapter that fits reports once`() {
        val h = Harness()
        h.reporter.offer(viewport(extent = 0.0))
        assertEquals(1, h.sent.size)
        assertEquals(0.0, h.sent.single().extent)
        h.reporter.offer(viewport(extent = 0.0))
        assertEquals(1, h.sent.size)
    }

    @Test
    fun `the last page decoding with nothing scrolling reports again`() {
        val h = Harness()
        h.reporter.offer(viewport(extent = 0.0, decoded = false))
        h.reporter.offer(viewport(extent = 0.0, decoded = true))
        assertEquals(2, h.sent.size)
        assertTrue(h.sent.last().lastPageDecoded)
    }

    @Test
    fun `an offset that moves alone waits for the interval`() {
        val h = Harness()
        h.reporter.offer(viewport(offset = 0.0))
        h.now += 10
        h.reporter.offer(viewport(offset = 50.0))
        assertEquals(1, h.sent.size)
        assertEquals(1, h.armed)
        h.advance(40)
        assertEquals(2, h.sent.size)
        assertEquals(50.0, h.sent.last().offset)
    }

    @Test
    fun `an offset after the interval is sent at once`() {
        val h = Harness()
        h.reporter.offer(viewport(offset = 0.0))
        h.now += 50
        h.reporter.offer(viewport(offset = 120.0))
        assertEquals(2, h.sent.size)
        assertEquals(0, h.armed)
    }

    @Test
    fun `a scroll that comes to rest sends its last offset`() {
        val h = Harness()
        h.reporter.offer(viewport(offset = 0.0))
        h.now += 5
        h.reporter.offer(viewport(offset = 33.0), settled = true)
        assertEquals(2, h.sent.size)
        assertEquals(33.0, h.sent.last().offset)
    }

    @Test
    fun `the newest offset is the one that is sent and one task is armed`() {
        val h = Harness()
        h.reporter.offer(viewport(offset = 0.0))
        h.now += 5
        h.reporter.offer(viewport(offset = 20.0))
        h.now += 5
        h.reporter.offer(viewport(offset = 80.0))
        assertEquals(1, h.armed)
        h.advance(60)
        assertEquals(2, h.sent.size)
        assertEquals(80.0, h.sent.last().offset)
    }

    @Test
    fun `a new extent is sent at once`() {
        val h = Harness()
        h.reporter.offer(viewport(extent = 4000.0))
        h.reporter.offer(viewport(extent = 5200.0))
        assertEquals(2, h.sent.size)
    }

    @Test
    fun `another chapter or page is sent at once`() {
        val h = Harness()
        h.reporter.offer(viewport(page = 0))
        h.reporter.offer(viewport(page = 1))
        h.reporter.offer(viewport(chapterId = "c2", page = 0))
        assertEquals(3, h.sent.size)
    }

    @Test
    fun `an offset that comes back to what was sent drops the held report`() {
        val h = Harness()
        h.reporter.offer(viewport(offset = 0.0))
        h.now += 5
        h.reporter.offer(viewport(offset = 30.0))
        h.now += 5
        h.reporter.offer(viewport(offset = 0.0))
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

    @Test
    fun `the last report sent is remembered`() {
        val h = Harness()
        h.reporter.offer(viewport(page = 4))
        assertEquals(4, h.reporter.lastSent?.page)
    }
}
