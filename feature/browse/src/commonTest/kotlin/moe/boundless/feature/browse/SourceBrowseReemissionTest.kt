package moe.boundless.feature.browse

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceFeed
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The installed list also emits on a pin, a setting, a move and the silent launch update. Only some of that matters here. */
class SourceBrowseReemissionTest {
    private val feeds = listOf(SourceFeed("popular", "Popular"), SourceFeed("latest", "Latest"))

    @Test
    fun `a pin of the source leaves paging the feed and the grid as they were`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.LoadMore)
            send(SourceBrowseEvent.SelectFeed("latest"))
            send(SourceBrowseEvent.LoadMore)
            val before = state
            val searchesBefore = client.searches.size

            installed.setPinned(SOURCE_ID, true)
            settle()

            assertSame(before.items, state.items)
            assertEquals(before.paging, state.paging)
            assertEquals("latest", state.selectedFeedId)
            assertEquals(searchesBefore, client.searches.size)
            assertEquals(true, state.source?.pinned)
        }

    @Test
    fun `a new version leaves paging the feed and the grid as they were`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.LoadMore)
            val before = state
            val searchesBefore = client.searches.size

            installed.add(testInstalled(id = SOURCE_ID, version = "2.0.0"))
            settle()

            assertSame(before, state)
            assertEquals(searchesBefore, client.searches.size)
        }

    @Test
    fun `a switch that the screen does not read changes nothing at all`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.LoadMore)
            val before = state

            installed.setAlwaysIncognito(SOURCE_ID, true)
            installed.setAllowAllHosts(SOURCE_ID, true)
            settle()

            assertSame(before, state)
        }

    @Test
    fun `a move in the installed list changes nothing`() =
        runBrowseTest(sources = listOf(testInstalled(id = "other"), testInstalled(id = SOURCE_ID)), feeds = feeds) {
            send(SourceBrowseEvent.LoadMore)
            val before = state

            installed.setOrder(listOf(SOURCE_ID, "other"))
            settle()

            assertSame(before, state)
        }

    @Test
    fun `a new name shows on the screen and keeps the grid`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.LoadMore)
            val before = state

            installed.add(testInstalled(id = SOURCE_ID, name = "Renamed"))
            settle()

            assertEquals("Renamed", state.source?.name)
            assertSame(before.items, state.items)
            assertEquals(before.paging, state.paging)
            assertEquals(2, client.searches.size)
        }

    @Test
    fun `new pinned feeds reorder the chips and keep the selected feed`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.LoadMore)
            assertEquals(listOf("popular", "latest"), state.feeds.map { it.id })
            val before = state

            installed.toggleFeedPinned(SOURCE_ID, "latest")
            settle()

            assertEquals(listOf("latest", "popular"), state.feeds.map { it.id })
            assertEquals(listOf(true, false), state.feeds.map { it.pinned })
            assertEquals("popular", state.selectedFeedId)
            assertSame(before.items, state.items)
            assertEquals(before.paging, state.paging)
            assertEquals(2, client.searches.size)
        }

    @Test
    fun `a new rating floor applies the rules to the titles already loaded without a request`() =
        runBrowseTest(rules = ContentRules(signedIn = true)) {
            assertTrue(state.items.none { it.coverBlurred })
            val searchesBefore = client.searches.size

            installed.setRatingOverride(SOURCE_ID, SourceContentRating.Mature)
            settle()

            assertEquals(20, state.items.size)
            assertTrue(state.items.all { it.coverBlurred })
            assertEquals(searchesBefore, client.searches.size)

            installed.setRatingOverride(SOURCE_ID, null)
            settle()

            assertTrue(state.items.none { it.coverBlurred })
            assertEquals(searchesBefore, client.searches.size)
        }

    @Test
    fun `a rating floor that hides every title goes on loading`() =
        runBrowseTest(pages = pagesOf(10), rules = ContentRules(ContentSettings(matureAction = ContentAction.Hide))) {
            assertEquals(20, state.items.size)
            val searchesBefore = client.searches.size

            installed.setRatingOverride(SOURCE_ID, SourceContentRating.Mature)
            settle()

            assertTrue(state.items.isEmpty())
            assertEquals(searchesBefore + 3, client.searches.size)
            assertTrue(state.paging.autoFillStopped)
            assertEquals(EmptyReason.AllHidden, state.emptyReason)
        }

    @Test
    fun `a lower override than the declared rating applies nothing`() =
        runBrowseTest(
            sources = listOf(testInstalled(id = SOURCE_ID, rating = SourceContentRating.Mature)),
            rules = ContentRules(signedIn = true),
            pages = pagesOf(2, rating = ContentRating.Mature),
        ) {
            val before = state

            installed.setRatingOverride(SOURCE_ID, SourceContentRating.Safe)
            settle()

            assertSame(before.items, state.items)
            assertFalse(state.items.isEmpty())
        }
}
