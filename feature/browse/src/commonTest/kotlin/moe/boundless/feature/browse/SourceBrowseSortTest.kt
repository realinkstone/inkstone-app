package moe.boundless.feature.browse

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SortOption
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceSearchQuery
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The source's own orders (`getSortOptions` and `sortId`) and the titles of one person from a title page's cast. */
class SourceBrowseSortTest {
    private val feeds = listOf(SourceFeed("popular", "Popular"), SourceFeed("latest", "Latest"))
    private val sorts = listOf(SortOption("rating", "Top Rated"), SortOption("new", "Recently Added"))

    @Test
    fun `the orders arrive with the genres and a chosen one is sent with the default feed`() =
        runBrowseTest(feeds = feeds) {
            client.sortResult = Outcome.Success(sorts)
            send(SourceBrowseEvent.SelectFeed("latest"))
            send(SourceBrowseEvent.LoadTags)

            assertEquals(sorts, state.sortOptions)

            send(SourceBrowseEvent.SelectSort("rating"))

            val query = client.searches.last()
            assertEquals("rating", query.sortId)
            assertEquals(SourceSearchQuery.DEFAULT_FEED, query.feed)
            assertNull(query.metadata)
            assertFalse(state.showsFeedRow)
            assertEquals("rating", state.sortId)

            send(SourceBrowseEvent.SelectSort(null))

            assertNull(client.searches.last().sortId)
            assertEquals("latest", client.searches.last().feed)
            assertTrue(state.showsFeedRow)
        }

    @Test
    fun `an order the source did not offer is never sent`() =
        runBrowseTest(feeds = feeds) {
            client.sortResult = Outcome.Success(sorts)
            send(SourceBrowseEvent.LoadTags)
            val asked = client.searches.size

            send(SourceBrowseEvent.SelectSort("made-up"))

            assertNull(state.sortId)
            assertEquals(asked, client.searches.size)
        }

    @Test
    fun `a source that fails to list its orders has none and still browses`() =
        runBrowseTest(feeds = feeds) {
            client.sortResult = Outcome.Failure(AppError.Source("no"))
            send(SourceBrowseEvent.LoadTags)

            assertEquals(emptyList(), state.sortOptions)
            assertTrue(client.searches.isNotEmpty())
        }

    @Test
    fun `a person's feed is asked even though the source does not declare it, and closing goes back`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.Search("berserk"))

            send(SourceBrowseEvent.OpenPersonFeed("cast:/ayeza/", "Ayeza Khan"))

            val query = client.searches.last()
            assertEquals("cast:/ayeza/", query.feed)
            assertNull(query.title)
            assertEquals("Ayeza Khan", state.personName)
            assertEquals("", state.query)
            assertFalse(state.showsFeedRow)

            send(SourceBrowseEvent.ClosePersonFeed)

            assertEquals("popular", client.searches.last().feed)
            assertNull(state.personName)
            assertTrue(state.showsFeedRow)
        }
}
