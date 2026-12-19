package moe.boundless.feature.browse.paging

import moe.boundless.core.model.SourceFeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeedSelectionTest {
    private val declared = listOf(SourceFeed("a", "A"), SourceFeed("b", "B"), SourceFeed("c", "C"))

    @Test
    fun `nothing is chosen before the feeds are read`() {
        val feeds = FeedSelection()

        assertNull(feeds.selectedId)
        assertTrue(feeds.chips.isEmpty())
        assertFalse(feeds.declares("a"))
    }

    @Test
    fun `reading the feeds chooses the first chip`() {
        val feeds = FeedSelection()

        feeds.declare(declared)

        assertEquals("a", feeds.selectedId)
        assertEquals(listOf("a", "b", "c"), feeds.chips.map { it.id })
        assertTrue(feeds.declares("b"))
        assertFalse(feeds.declares("z"))
    }

    @Test
    fun `a pinned feed leads and is chosen first`() {
        val feeds = FeedSelection()
        feeds.pin(listOf("c"))

        feeds.declare(declared)

        assertEquals(listOf("c", "a", "b"), feeds.chips.map { it.id })
        assertEquals("c", feeds.selectedId)
    }

    @Test
    fun `a source that declares no feed chooses nothing`() {
        val feeds = FeedSelection()

        feeds.declare(emptyList())

        assertNull(feeds.selectedId)
        assertTrue(feeds.chips.isEmpty())
    }

    @Test
    fun `a new pin reorders the chips and keeps the choice`() {
        val feeds = FeedSelection()
        feeds.declare(declared)
        feeds.select("b")

        feeds.pin(listOf("c"))

        assertEquals(listOf("c", "a", "b"), feeds.chips.map { it.id })
        assertEquals("b", feeds.selectedId)
    }

    @Test
    fun `the same pins change nothing`() {
        val feeds = FeedSelection()
        feeds.pin(listOf("c"))
        feeds.declare(declared)
        val chips = feeds.chips

        feeds.pin(listOf("c"))

        assertTrue(chips === feeds.chips)
    }

    @Test
    fun `reading the feeds again keeps a choice that is still declared`() {
        val feeds = FeedSelection()
        feeds.declare(declared)
        feeds.select("c")

        feeds.declare(listOf(SourceFeed("c", "C"), SourceFeed("d", "D")))

        assertEquals("c", feeds.selectedId)
    }

    @Test
    fun `reading the feeds again chooses the first chip when the choice is gone`() {
        val feeds = FeedSelection()
        feeds.declare(declared)
        feeds.select("c")

        feeds.declare(listOf(SourceFeed("d", "D"), SourceFeed("e", "E")))

        assertEquals("d", feeds.selectedId)
    }
}
