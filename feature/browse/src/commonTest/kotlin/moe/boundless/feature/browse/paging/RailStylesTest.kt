package moe.boundless.feature.browse.paging

import moe.boundless.feature.browse.FeedChip
import moe.boundless.feature.browse.RailModule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private fun feed(
    name: String,
    id: String = name.lowercase(),
) = FeedChip(id = id, name = name, pinned = false)

private fun assign(vararg names: String) = RailStyles.assign(names.map { feed(it) })

class RailStylesTest {
    private fun invariants(out: List<RailModule>) {
        if (out.isEmpty()) return
        assertEquals(RailModule.Spotlight, out.first())
        for (i in 1 until out.size) {
            assertNotEquals(RailModule.Spotlight, out[i])
            if (i > 1) assertNotEquals(out[i - 1], out[i], "neighbors never match at $i in $out")
        }
        if (out.size > 1) assertNotEquals(RailModule.Plates, out[1], "the rail under the lead is never Plates")
    }

    @Test
    fun `no feed is no module and one feed is the Spotlight alone`() {
        assertEquals(emptyList(), RailStyles.assign(emptyList()))
        assertEquals(listOf(RailModule.Spotlight), assign("Trending"))
    }

    @Test
    fun `a feed keeps its first choice over a neighbor's fallback`() {
        val out = assign("Trending", "Popular", "Latest")

        assertEquals(RailModule.Ledger, out[2])
        invariants(out)
    }

    @Test
    fun `chapters beat top and rated beats top`() {
        assertEquals(RailModule.Ledger, RailStyles.preferences(feed("Most Chapters")).first())
        assertEquals(RailModule.Plates, RailStyles.preferences(feed("Top Rated")).first())
        assertTrue(RailStyles.isRatingFeedName("Top Rated"))
        assertFalse(RailStyles.isRatingFeedName("Top Today"))
        assertEquals(RailModule.Plates, RailStyles.preferences(feed("Top Today")).first())
        assertTrue(RailStyles.preferences(feed("Random")).isEmpty())
    }

    @Test
    fun `an id speaks for a feed whose name says nothing`() {
        assertEquals(RailModule.Ledger, RailStyles.preferences(feed("Zzz", id = "latest-updates")).first())
    }

    @Test
    fun `alphabetical feeds are found by name by an en dash or by an id`() {
        assertTrue(RailStyles.isAlphaFeed(feed("A-Z")))
        assertTrue(RailStyles.isAlphaFeed(feed("A–Z", id = "x")))
        assertTrue(RailStyles.isAlphaFeed(feed("Directory", id = "alphabet")))
        assertFalse(RailStyles.isAlphaFeed(feed("Latest")))
        assertTrue(RailStyles.isReverseAlpha(feed("Z-A")))
        assertFalse(RailStyles.isReverseAlpha(feed("A-Z")))
    }

    @Test
    fun `lists of feed names keep the invariants`() {
        val pool =
            listOf(
                "Latest",
                "New",
                "Trending",
                "Most Views",
                "Top Rated",
                "A-Z",
                "Completed",
                "Random",
                "Popular",
                "Weekly",
                "Catalog",
                "Hot",
            )
        for (seed in 0 until 40) {
            val names = List(2 + seed % 9) { k -> pool[(seed * 7 + k * 5 + k * k) % pool.size] }
            invariants(assign(*names.toTypedArray()))
        }
        invariants(assign("A", "B", "C", "D", "E", "F"))
    }

    @Test
    fun `a catalog feed asks for the Sheet and a popularity feed for Plates`() {
        val out = assign("Trending", "Latest", "Popular", "All Series")

        assertEquals(listOf(RailModule.Spotlight, RailModule.Ledger, RailModule.Plates, RailModule.Sheet), out)
    }
}
