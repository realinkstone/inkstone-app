package moe.boundless.feature.browse.paging

import moe.boundless.core.model.SourceFeed
import moe.boundless.feature.browse.FeedChip
import kotlin.test.Test
import kotlin.test.assertEquals

class FeedChipsTest {
    private val declared = listOf(SourceFeed("a", "A"), SourceFeed("b", "B"), SourceFeed("c", "C"))

    @Test
    fun `without pins the chips keep the order of the source`() {
        assertEquals(
            listOf(FeedChip("a", "A", false), FeedChip("b", "B", false), FeedChip("c", "C", false)),
            feedChips(declared, emptyList()),
        )
    }

    @Test
    fun `pinned feeds lead in the order they were pinned`() {
        val chips = feedChips(declared, listOf("c", "a"))

        assertEquals(listOf("c", "a", "b"), chips.map { it.id })
        assertEquals(listOf(true, true, false), chips.map { it.pinned })
    }

    @Test
    fun `a pinned id the source does not declare is ignored`() {
        assertEquals(listOf("b", "a", "c"), feedChips(declared, listOf("gone", "b")).map { it.id })
    }

    @Test
    fun `a pinned id that is listed twice leads once`() {
        assertEquals(listOf("b", "a", "c"), feedChips(declared, listOf("b", "b")).map { it.id })
    }

    @Test
    fun `a feed id the source repeats keeps its first entry`() {
        val chips = feedChips(listOf(SourceFeed("a", "First"), SourceFeed("b", "B"), SourceFeed("a", "Second")), listOf("a"))

        assertEquals(listOf(FeedChip("a", "First", true), FeedChip("b", "B", false)), chips)
    }

    @Test
    fun `no feeds give no chips`() {
        assertEquals(emptyList(), feedChips(emptyList(), listOf("a")))
    }
}
