package moe.boundless.feature.browse

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SearchTag
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SourceBrowseTagsTest {
    private val feeds = listOf(SourceFeed("popular", "Popular"), SourceFeed("latest", "Latest"))
    private val action = SearchTag("action", "Action")
    private val drama = SearchTag("drama", "Drama")

    @Test
    fun `choosing a tag with no search text asks the default feed and hides the feed row`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.SelectFeed("latest"))

            send(SourceBrowseEvent.ToggleTag("action"))

            val query = client.searches.last()
            assertEquals(SourceSearchQuery.DEFAULT_FEED, query.feed)
            assertEquals(listOf("action"), query.includedTagIds)
            assertNull(query.title)
            assertNull(query.metadata)
            assertFalse(state.showsFeedRow)
            assertEquals(listOf("action"), state.tags.selectedIds)
            assertEquals("latest", state.selectedFeedId)
        }

    @Test
    fun `one tap steps a tag round from chosen to left out to off`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.CycleTag("action"))
            assertEquals(listOf("action"), client.searches.last().includedTagIds)
            assertEquals(emptyList(), client.searches.last().excludedTagIds)

            send(SourceBrowseEvent.CycleTag("action"))
            assertEquals(emptyList(), client.searches.last().includedTagIds)
            assertEquals(listOf("action"), client.searches.last().excludedTagIds)
            assertEquals(listOf("action"), state.tags.excludedIds)
            assertEquals(emptyList(), state.tags.selectedIds)

            send(SourceBrowseEvent.CycleTag("action"))
            assertEquals(emptyList(), client.searches.last().excludedTagIds)
            assertEquals(emptyList(), state.tags.excludedIds)
        }

    @Test
    fun `a tag left out narrows the request like a chosen one and hides the feed row`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.SelectFeed("latest"))

            send(SourceBrowseEvent.ExcludeTag("horror"))

            val query = client.searches.last()
            assertEquals(SourceSearchQuery.DEFAULT_FEED, query.feed)
            assertEquals(listOf("horror"), query.excludedTagIds)
            assertFalse(state.showsFeedRow)

            send(SourceBrowseEvent.ClearTags)

            assertEquals("latest", client.searches.last().feed)
            assertEquals(emptyList(), client.searches.last().excludedTagIds)
            assertTrue(state.showsFeedRow)
        }

    @Test
    fun `choosing a tag takes it out of the ones left out and the reverse`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.ExcludeTag("a"))
            send(SourceBrowseEvent.ToggleTag("a"))

            assertEquals(listOf("a"), state.tags.selectedIds)
            assertEquals(emptyList(), state.tags.excludedIds)

            send(SourceBrowseEvent.ExcludeTag("a"))

            assertEquals(emptyList(), state.tags.selectedIds)
            assertEquals(listOf("a"), state.tags.excludedIds)
        }

    @Test
    fun `clearing the tags asks the selected feed again`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.SelectFeed("latest"))
            send(SourceBrowseEvent.ToggleTag("action"))

            send(SourceBrowseEvent.ClearTags)

            val query = client.searches.last()
            assertEquals("latest", query.feed)
            assertEquals(emptyList(), query.includedTagIds)
            assertTrue(state.showsFeedRow)
            assertEquals(emptyList(), state.tags.selectedIds)
        }

    @Test
    fun `unchoosing the last tag asks the selected feed again`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.ToggleTag("action"))

            send(SourceBrowseEvent.ToggleTag("action"))

            assertEquals("popular", client.searches.last().feed)
            assertTrue(state.showsFeedRow)
        }

    @Test
    fun `tags are sent in the order they were chosen and each change starts again`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.LoadMore)
            val searchesBefore = client.searches.size

            send(SourceBrowseEvent.ToggleTag("b"))
            send(SourceBrowseEvent.ToggleTag("a"))

            assertEquals(searchesBefore + 2, client.searches.size)
            assertEquals(listOf("b", "a"), client.searches.last().includedTagIds)
            assertNull(client.searches.last().metadata)
            assertEquals(titlesOf(0).map { it.mangaId }, shownIds)

            send(SourceBrowseEvent.ToggleTag("b"))

            assertEquals(listOf("a"), client.searches.last().includedTagIds)
        }

    @Test
    fun `a search and a tag are sent together on the default feed`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.Search("naruto"))
            send(SourceBrowseEvent.ToggleTag("action"))

            val query = client.searches.last()
            assertEquals("naruto", query.title)
            assertEquals(listOf("action"), query.includedTagIds)
            assertEquals(SourceSearchQuery.DEFAULT_FEED, query.feed)

            send(SourceBrowseEvent.Search(""))

            assertEquals(SourceSearchQuery.DEFAULT_FEED, client.searches.last().feed)
            assertFalse(state.showsFeedRow)
        }

    @Test
    fun `the next page keeps the chosen tags`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.ToggleTag("action"))
            send(SourceBrowseEvent.LoadMore)

            assertEquals(listOf("action"), client.searches.last().includedTagIds)
            assertEquals("""{"p":1}""", client.searches.last().metadata)
        }

    @Test
    fun `clearing tags when none are chosen sends nothing`() =
        runBrowseTest(feeds = feeds) {
            val before = state

            send(SourceBrowseEvent.ClearTags)

            assertSame(before, state)
            assertEquals(1, client.searches.size)
        }

    @Test
    fun `loading the tags asks the source once and leaves the grid alone`() =
        runBrowseTest(feeds = feeds) {
            client.tagsResult = Outcome.Success(listOf(action, drama))
            val itemsBefore = state.items

            send(SourceBrowseEvent.LoadTags)

            assertEquals(TagStatus.Ready, state.tags.status)
            assertEquals(listOf(action, drama), state.tags.available)
            assertSame(itemsBefore, state.items)
            assertEquals(1, client.searches.size)

            send(SourceBrowseEvent.LoadTags)

            assertEquals(1, client.tagCalls)
            assertEquals(TagStatus.Ready, state.tags.status)
        }

    @Test
    fun `the tags show as loading while the source answers`() =
        runBrowseTest(feeds = feeds) {
            val gate = CompletableDeferred<Unit>()
            runtime.clients[SOURCE_ID] =
                object : SourceClient by client {
                    override suspend fun searchTags(): Outcome<List<SearchTag>> {
                        gate.await()
                        return Outcome.Success(listOf(action))
                    }
                }

            send(SourceBrowseEvent.LoadTags)
            assertEquals(TagStatus.Loading, state.tags.status)
            assertTrue(state.tags.showsFilterButton)

            send(SourceBrowseEvent.LoadTags)
            gate.complete(Unit)
            settle()

            assertEquals(TagStatus.Ready, state.tags.status)
            assertEquals(listOf(action), state.tags.available)
        }

    @Test
    fun `tags with a repeated id are listed once with the first entry`() =
        runBrowseTest(feeds = feeds) {
            client.tagsResult = Outcome.Success(listOf(action, SearchTag("action", "Action again"), drama))

            send(SourceBrowseEvent.LoadTags)

            assertEquals(listOf(action, drama), state.tags.available)
        }

    @Test
    fun `a source that declares no filter is unavailable and is not asked twice`() =
        runBrowseTest(feeds = feeds) {
            client.tagsResult = Outcome.Success(emptyList())

            send(SourceBrowseEvent.LoadTags)

            assertEquals(TagStatus.Unavailable, state.tags.status)
            assertFalse(state.tags.showsFilterButton)

            send(SourceBrowseEvent.LoadTags)

            assertEquals(1, client.tagCalls)
            assertEquals(TagStatus.Unavailable, state.tags.status)
        }

    @Test
    fun `a failed call makes the tags failed and the next ask tries again`() =
        runBrowseTest(feeds = feeds) {
            client.tagsResult = Outcome.Failure(AppError.Source("filter down"))

            send(SourceBrowseEvent.LoadTags)

            assertEquals(TagStatus.Failed, state.tags.status)
            assertTrue(state.tags.showsFilterButton)
            assertTrue(state.tags.available.isEmpty())

            client.tagsResult = Outcome.Success(listOf(action))
            send(SourceBrowseEvent.LoadTags)

            assertEquals(TagStatus.Ready, state.tags.status)
            assertEquals(listOf(action), state.tags.available)
            assertEquals(2, client.tagCalls)
        }

    @Test
    fun `a source that cannot be loaded makes the tags failed`() =
        runBrowseTest(feeds = feeds) {
            runtime.loadFailures[SOURCE_ID] = AppError.Source("will not load")

            send(SourceBrowseEvent.LoadTags)

            assertEquals(TagStatus.Failed, state.tags.status)
            assertEquals(0, client.tagCalls)
        }

    @Test
    fun `the chosen tags stay chosen while the tags load`() =
        runBrowseTest(feeds = feeds) {
            client.tagsResult = Outcome.Success(listOf(action, drama))
            send(SourceBrowseEvent.ToggleTag("drama"))

            send(SourceBrowseEvent.LoadTags)

            assertEquals(listOf("drama"), state.tags.selectedIds)
            assertEquals(TagStatus.Ready, state.tags.status)
        }

    @Test
    fun `loading the tags of a source that cannot be browsed asks nothing`() =
        runBrowseTest(sources = listOf(testInstalled(id = SOURCE_ID, enabled = false))) {
            send(SourceBrowseEvent.LoadTags)

            assertEquals(TagStatus.NotLoaded, state.tags.status)
            assertEquals(0, client.tagCalls)
        }

    @Test
    fun `an answer that comes after the source left is dropped`() =
        runBrowseTest(feeds = feeds) {
            val gate = CompletableDeferred<Unit>()
            runtime.clients[SOURCE_ID] =
                object : SourceClient by client {
                    override suspend fun searchTags(): Outcome<List<SearchTag>> {
                        gate.await()
                        return Outcome.Success(listOf(action))
                    }
                }
            send(SourceBrowseEvent.LoadTags)
            assertEquals(TagStatus.Loading, state.tags.status)

            installed.setEnabled(SOURCE_ID, false)
            settle()

            assertEquals(TagStatus.NotLoaded, state.tags.status)

            gate.complete(Unit)
            settle()

            assertEquals(TagStatus.NotLoaded, state.tags.status)
            assertTrue(state.tags.available.isEmpty())
        }

    @Test
    fun `tags that were loaded survive the source being switched off and on`() =
        runBrowseTest(feeds = feeds) {
            client.tagsResult = Outcome.Success(listOf(action))
            send(SourceBrowseEvent.LoadTags)

            installed.setEnabled(SOURCE_ID, false)
            installed.setEnabled(SOURCE_ID, true)
            settle()

            assertEquals(TagStatus.Ready, state.tags.status)
            assertEquals(1, client.tagCalls)
        }
}
