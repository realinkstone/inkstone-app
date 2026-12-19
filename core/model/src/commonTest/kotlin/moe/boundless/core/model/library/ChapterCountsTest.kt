package moe.boundless.core.model.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Ports of the `newlyArrivedChapterCount` group of `library_update_decision_test.dart` and the count rules of `LibraryStore`. */
class ChapterCountsTest {
    @Test
    fun `a first ever total is a quiet baseline and never new`() {
        val change = ChapterCounts.observe(known = null, newCount = 0, observed = 40)

        assertEquals(ChapterCounts.Change(known = 40, newCount = 0, gained = null), change)
    }

    @Test
    fun `a total that has not moved past what was known changes nothing`() {
        assertNull(ChapterCounts.observe(known = 40, newCount = 3, observed = 40))
        assertNull(ChapterCounts.observe(known = 40, newCount = 3, observed = 12))
    }

    @Test
    fun `a higher total reports exactly the difference and adds it to the new count`() {
        val change = ChapterCounts.observe(known = 40, newCount = 2, observed = 45)

        assertEquals(ChapterCounts.Change(known = 45, newCount = 7, gained = 5), change)
    }
}
