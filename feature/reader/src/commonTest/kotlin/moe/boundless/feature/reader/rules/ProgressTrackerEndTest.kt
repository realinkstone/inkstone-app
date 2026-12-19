package moe.boundless.feature.reader.rules

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProgressTrackerEndTest {
    @Test
    fun `a chapter read to its 100 percent counts as read when the reader leaves`() {
        val tracker = ProgressTracker()
        tracker.open("c9", seed = null)
        tracker.moved("c9", 1.0)

        assertEquals("c9", tracker.reachedEnd())
    }

    @Test
    fun `a chapter short of 100 percent does not`() {
        val tracker = ProgressTracker()
        tracker.open("c9", seed = null)
        tracker.moved("c9", 0.95)

        assertNull(tracker.reachedEnd())
    }

    @Test
    fun `a restored position that has not landed yet is no reading`() {
        val tracker = ProgressTracker()
        tracker.open("c9", seed = 0.97)

        assertNull(tracker.reachedEnd())
    }
}
