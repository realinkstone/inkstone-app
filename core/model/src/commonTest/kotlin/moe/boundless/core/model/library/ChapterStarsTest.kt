package moe.boundless.core.model.library

import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Ported from the Flutter `chapter_bookmarks_store_test.dart`, with the time given instead of read. */
class ChapterStarsTest {
    private val m = SeriesRef("ext", "m")
    private val other = SeriesRef("ext", "other")

    @Test
    fun `stars added on two devices both survive a merge`() {
        val deviceA = ChapterStars().setStarred(m, listOf("a"), true, now = 10)
        val local = ChapterStars().setStarred(m, listOf("b"), true, now = 11).setStarred(other, listOf("z"), true, now = 12)

        val merged = local.merge(deviceA)

        assertTrue(merged.isStarred(m, "a"))
        assertTrue(merged.isStarred(m, "b"))
        assertTrue(merged.isStarred(other, "z"))
    }

    @Test
    fun `a stale backup does not remove a newer star or add a removed one`() {
        val older = ChapterStars().setStarred(m, listOf("a", "b"), true, now = 10)
        val local = older.setStarred(m, listOf("a"), false, now = 20).setStarred(m, listOf("c"), true, now = 21)

        val merged = local.merge(older)

        assertFalse(merged.isStarred(m, "a"))
        assertTrue(merged.isStarred(m, "b"))
        assertTrue(merged.isStarred(m, "c"))
    }

    @Test
    fun `a removal on another device propagates to a star older than it`() {
        val withStar = ChapterStars().setStarred(m, listOf("a"), true, now = 10)
        val withRemoval = withStar.setStarred(m, listOf("a"), false, now = 20)

        assertTrue(withStar.isStarred(m, "a"))
        assertFalse(withStar.merge(withRemoval).isStarred(m, "a"))
    }

    @Test
    fun `a star made again after a removal beats that removal`() {
        val removed = ChapterStars().setStarred(m, listOf("a"), true, now = 10).setStarred(m, listOf("a"), false, now = 11)
        val local = removed.setStarred(m, listOf("a"), true, now = 20)

        assertTrue(local.merge(removed).isStarred(m, "a"))
    }

    @Test
    fun `a star with no timestamp is never removed by a merge`() {
        val legacy = ChapterStars(starred = mapOf("ext|m" to setOf("legacy")))
        val deletion = ChapterStars(removed = mapOf("ext|m" to mapOf("legacy" to 9_999L)))

        assertTrue(legacy.merge(deletion).isStarred(m, "legacy"))
    }

    @Test
    fun `a backup written before timestamps existed merges as plain stars`() {
        val local = ChapterStars().setStarred(m, listOf("new"), true, now = 10)
        val old = ChapterStars(starred = mapOf("ext|m" to setOf("old1", "old2")))

        val merged = local.merge(old)

        assertTrue(merged.isStarred(m, "new"))
        assertTrue(merged.isStarred(m, "old1"))
        assertTrue(merged.isStarred(m, "old2"))
    }

    @Test
    fun `a newer stamp on a star both sides have is taken`() {
        val local = ChapterStars().setStarred(m, listOf("a"), true, now = 10)
        val newer = ChapterStars().setStarred(m, listOf("a"), true, now = 30)

        assertEquals(
            30L,
            local
                .merge(newer)
                .stamps
                .getValue("ext|m")
                .getValue("a"),
        )
    }

    @Test
    fun `a merge of the same state changes nothing`() {
        val stars = ChapterStars().setStarred(m, listOf("a"), true, now = 10).setStarred(m, listOf("b"), true, now = 11)

        assertSame(stars, stars.merge(stars))
    }

    @Test
    fun `removal records are capped and the oldest go first`() {
        var stars = ChapterStars()
        repeat(ChapterStars.MAX_REMOVALS + 10) { i ->
            stars =
                stars.setStarred(m, listOf("c$i"), true, now = i.toLong() * 2).setStarred(m, listOf("c$i"), false, now = i.toLong() * 2 + 1)
        }

        val removed = stars.removed.getValue("ext|m")

        assertEquals(ChapterStars.MAX_REMOVALS, removed.size)
        assertNull(removed["c0"])
        assertTrue("c${ChapterStars.MAX_REMOVALS + 9}" in removed)
    }

    @Test
    fun `toggle and setStarred leave a title with no stars out`() {
        val on = ChapterStars().toggle(m, "a", now = 1)
        assertTrue(on.isStarred(m, "a"))
        assertTrue(on.hasStarred(m))

        val off = on.toggle(m, "a", now = 2)
        assertFalse(off.isStarred(m, "a"))
        assertFalse(off.hasStarred(m))
        assertFalse(off.starred.containsKey("ext|m"))
        assertSame(off, off.setStarred(m, listOf("a"), false, now = 3))
    }

    @Test
    fun `the starred order is the order of starring and the titles are listed`() {
        val stars = ChapterStars().setStarred(m, listOf("b", "a"), true, now = 1).setStarred(other, listOf("z"), true, now = 2)

        assertEquals(listOf("b", "a"), stars.starredIn(m).toList())
        assertEquals(setOf(m, other), stars.titles())
    }

    @Test
    fun `a title key splits at the first bar`() {
        assertEquals(SeriesRef("a", "b|c"), ChapterStars.seriesOf("a|b|c"))
        assertNull(ChapterStars.seriesOf("nobar"))
        assertEquals("ext|m", ChapterStars.titleKey(m))
    }
}
