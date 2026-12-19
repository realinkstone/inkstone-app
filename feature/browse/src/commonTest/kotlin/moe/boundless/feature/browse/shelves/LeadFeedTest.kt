package moe.boundless.feature.browse.shelves

import moe.boundless.core.model.SourceFeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LeadFeedTest {
    private fun feed(
        id: String,
        name: String = id,
    ) = SourceFeed(id, name)

    @Test
    fun `a source that declares no feed has no lead`() {
        assertNull(LeadFeed.pick(emptyList(), emptyList()))
    }

    @Test
    fun `a feed the reader pinned always leads the first pinned one if there are several`() {
        val feeds = listOf(feed("trending"), feed("latest"), feed("genre-action", "Action"))

        assertEquals("genre-action", LeadFeed.pick(feeds, listOf("genre-action", "latest"))?.id)
        assertEquals("latest", LeadFeed.pick(feeds, listOf("missing", "latest"))?.id, "a pin the source does not declare is ignored")
    }

    @Test
    fun `trending leads before popular`() {
        val feeds = listOf(feed("recent", "Latest Updates"), feed("pop", "Popular"), feed("trend", "Trending Now"))

        assertEquals("trend", LeadFeed.pick(feeds, emptyList())?.id)
    }

    @Test
    fun `popular hot or top lead when there is no trending`() {
        assertEquals("p", LeadFeed.pick(listOf(feed("n", "New"), feed("p", "Popular")), emptyList())?.id)
        assertEquals("h", LeadFeed.pick(listOf(feed("n", "New"), feed("h", "Hot Today")), emptyList())?.id)
        assertEquals("t", LeadFeed.pick(listOf(feed("n", "New"), feed("t", "Top Rated")), emptyList())?.id)
    }

    @Test
    fun `the first feed that is not a list of the newest leads when nothing is trending or popular`() {
        val feeds = listOf(feed("recent", "Latest Updates"), feed("all", "All Series"), feed("az", "A to Z"))

        assertEquals("all", LeadFeed.pick(feeds, emptyList())?.id)
    }

    @Test
    fun `a source with only newest feeds leads with its first`() {
        val feeds = listOf(feed("recent", "Latest Updates"), feed("new", "New Series"))

        assertEquals("recent", LeadFeed.pick(feeds, emptyList())?.id)
    }

    @Test
    fun `a feed id the source repeats counts once`() {
        val feeds = listOf(feed("a", "Alpha"), feed("a", "Alpha again"), feed("b", "Beta"))

        assertEquals("a", LeadFeed.pick(feeds, emptyList())?.id)
    }
}
