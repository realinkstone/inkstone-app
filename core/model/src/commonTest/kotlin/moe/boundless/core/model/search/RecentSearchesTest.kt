package moe.boundless.core.model.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** The recent searches cases of the Flutter `search_screen_options_test`, over the list rules. */
class RecentSearchesTest {
    @Test
    fun `a submitted query goes first`() {
        assertEquals(listOf("naruto", "bleach"), RecentSearches.remember(listOf("bleach"), "naruto"))
    }

    @Test
    fun `a query that differs only in case replaces the earlier copy`() {
        val once = RecentSearches.remember(emptyList(), "one piece")

        assertEquals(listOf("ONE PIECE"), RecentSearches.remember(once, "ONE PIECE"))
    }

    @Test
    fun `an earlier copy deeper in the list moves to the front`() {
        assertEquals(listOf("A", "c", "b"), RecentSearches.remember(listOf("c", "b", "a"), "A"))
    }

    @Test
    fun `the list is capped and keeps the newest`() {
        var recent = emptyList<String>()
        for (i in 0 until 20) recent = RecentSearches.remember(recent, "query $i")

        assertEquals(RecentSearches.MAX, recent.size)
        assertEquals("query 19", recent.first())
        assertEquals("query 4", recent.last())
    }

    @Test
    fun `a blank query is ignored`() {
        val recent = listOf("a")

        assertSame(recent, RecentSearches.remember(recent, "   "))
        assertSame(recent, RecentSearches.remember(recent, ""))
    }

    @Test
    fun `the newest query typed again exactly changes nothing`() {
        val recent = listOf("naruto", "bleach")

        assertSame(recent, RecentSearches.remember(recent, "naruto"))
    }

    @Test
    fun `a query is trimmed before it is kept`() {
        assertEquals(listOf("naruto"), RecentSearches.remember(emptyList(), "  naruto  "))
    }

    @Test
    fun `a word typed slowly leaves one entry`() {
        var recent = RecentSearches.remember(emptyList(), "naru", typing = true)
        recent = RecentSearches.remember(recent, "naruto", typing = true)

        assertEquals(listOf("naruto"), recent)
    }

    @Test
    fun `typing only replaces an entry that the new text extends`() {
        val recent = RecentSearches.remember(listOf("naruto"), "bleach", typing = true)

        assertEquals(listOf("bleach", "naruto"), recent)
    }

    @Test
    fun `typing a shorter word keeps the longer one`() {
        assertEquals(listOf("naru", "naruto"), RecentSearches.remember(listOf("naruto"), "naru", typing = true))
    }

    @Test
    fun `without typing an extended word adds a second entry`() {
        assertEquals(listOf("naruto", "naru"), RecentSearches.remember(listOf("naru"), "naruto"))
    }

    @Test
    fun `removing one query keeps the rest in order`() {
        assertEquals(listOf("naruto"), RecentSearches.remove(listOf("naruto", "bleach"), "bleach"))
        assertEquals(listOf("naruto"), RecentSearches.remove(listOf("naruto"), "missing"))
    }

    @Test
    fun `stored text is trimmed deduplicated ignoring case and capped`() {
        val stored = listOf(" Naruto ", "naruto", "", "  ", "Bleach") + List(20) { "q$it" }

        val read = RecentSearches.normalized(stored)

        assertEquals(RecentSearches.MAX, read.size)
        assertEquals(listOf("Naruto", "Bleach", "q0"), read.take(3))
    }

    @Test
    fun `nothing stored reads as an empty list`() {
        assertEquals(emptyList(), RecentSearches.normalized(null))
    }
}
