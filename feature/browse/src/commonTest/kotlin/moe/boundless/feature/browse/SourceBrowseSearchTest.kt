package moe.boundless.feature.browse

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SourceBrowseSearchTest {
    private val feeds = listOf(SourceFeed("popular", "Popular"), SourceFeed("latest", "Latest"))

    @Test
    fun `a search sends the trimmed text on the default feed and hides the feed row`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.Search("  one piece \n"))

            val query = client.searches.last()
            assertEquals("one piece", query.title)
            assertEquals(SourceSearchQuery.DEFAULT_FEED, query.feed)
            assertNull(query.metadata)
            assertEquals("one piece", state.query)
            assertFalse(state.showsFeedRow)
            assertEquals("popular", state.selectedFeedId)
        }

    @Test
    fun `a search starts from the first page and replaces the grid`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.LoadMore)
            assertEquals(40, state.items.size)

            send(SourceBrowseEvent.Search("naruto"))

            assertEquals(titlesOf(0).map { it.mangaId }, shownIds)
            assertEquals(1, state.paging.pagesLoaded)
        }

    @Test
    fun `clearing the search goes back to the selected feed`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.SelectFeed("latest"))
            send(SourceBrowseEvent.Search("naruto"))

            send(SourceBrowseEvent.Search(""))

            val query = client.searches.last()
            assertEquals("latest", query.feed)
            assertNull(query.title)
            assertEquals("", state.query)
            assertTrue(state.showsFeedRow)
        }

    @Test
    fun `a blank search clears the search`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.Search("naruto"))

            send(SourceBrowseEvent.Search("   "))

            assertEquals("", state.query)
            assertNull(client.searches.last().title)
            assertEquals("popular", client.searches.last().feed)
        }

    @Test
    fun `searching for the same text again sends nothing`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.Search("naruto"))
            val searchesBefore = client.searches.size
            val before = state

            send(SourceBrowseEvent.Search(" naruto "))

            assertEquals(searchesBefore, client.searches.size)
            assertSame(before, state)
        }

    @Test
    fun `clearing a search that was never made sends nothing`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.Search(""))

            assertEquals(1, client.searches.size)
        }

    @Test
    fun `selecting a feed during a search keeps the search and is used once it is cleared`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.Search("naruto"))
            val searchesBefore = client.searches.size

            send(SourceBrowseEvent.SelectFeed("latest"))

            assertEquals(searchesBefore, client.searches.size)
            assertEquals("latest", state.selectedFeedId)
            assertEquals("naruto", state.query)

            send(SourceBrowseEvent.Search(""))

            assertEquals("latest", client.searches.last().feed)
        }

    @Test
    fun `the next page of a search keeps the text and the default feed`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.Search("naruto"))
            send(SourceBrowseEvent.LoadMore)

            val last = client.searches.last()
            assertEquals("naruto", last.title)
            assertEquals(SourceSearchQuery.DEFAULT_FEED, last.feed)
            assertEquals("""{"p":1}""", last.metadata)
        }

    @Test
    fun `a search on a source with two media carries the medium`() =
        runBrowseTest(sources = listOf(testInstalled(id = SOURCE_ID, medium = SourceMedium.Both))) {
            send(SourceBrowseEvent.SelectMedium(SourceMedium.Novel))
            send(SourceBrowseEvent.Search("dune"))

            assertEquals(SourceMedium.Novel, client.searches.last().medium)
            assertEquals("dune", client.searches.last().title)
        }

    @Test
    fun `the answer of a replaced query is dropped however late it comes`() =
        runBrowseTest(pages = null, feeds = feeds, settle = false) {
            val gate = CompletableDeferred<Unit>()
            client.searchHandler = { query ->
                if (query.title == null) {
                    gate.await()
                    Outcome.Success(SourceSearchPage(listOf(testManga("old1"), testManga("old2")), null))
                } else {
                    Outcome.Success(SourceSearchPage(listOf(testManga("new1")), null))
                }
            }
            settle()
            assertTrue(state.paging.isLoading)

            send(SourceBrowseEvent.Search("naruto"))
            assertEquals(listOf("new1"), shownIds)

            gate.complete(Unit)
            settle()

            assertEquals(listOf("new1"), shownIds)
            assertEquals(1, state.paging.pagesLoaded)
            assertFalse(state.paging.isLoading)
        }

    @Test
    fun `the answer of a feed that was left is dropped`() =
        runBrowseTest(pages = null, feeds = feeds, settle = false) {
            val gate = CompletableDeferred<Unit>()
            client.searchHandler = { query ->
                if (query.feed == "popular") gate.await()
                Outcome.Success(SourceSearchPage(listOf(testManga("from-${query.feed}")), null))
            }
            settle()

            send(SourceBrowseEvent.SelectFeed("latest"))
            gate.complete(Unit)
            settle()

            assertEquals(listOf("from-latest"), shownIds)
        }
}
