package moe.boundless.feature.browse

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SourceBrowseFeedsTest {
    private val feeds = listOf(SourceFeed("popular", "Popular"), SourceFeed("latest", "Latest"), SourceFeed("random", "Random"))

    private fun chipIds(state: SourceBrowseUiState) = state.feeds.map { it.id }

    @Test
    fun `the feeds of the source are the chips and the first one is asked`() =
        runBrowseTest(feeds = feeds) {
            assertEquals(
                listOf(FeedChip("popular", "Popular", false), FeedChip("latest", "Latest", false), FeedChip("random", "Random", false)),
                state.feeds,
            )
            assertEquals("popular", state.selectedFeedId)
            assertEquals("popular", client.searches.single().feed)
            assertTrue(state.showsFeedRow)
        }

    @Test
    fun `a source that declares no feed shows no chip row and asks the default feed`() =
        runBrowseTest(feeds = emptyList()) {
            assertTrue(state.feeds.isEmpty())
            assertNull(state.selectedFeedId)
            assertFalse(state.showsFeedRow)
            assertEquals(SourceSearchQuery.DEFAULT_FEED, client.searches.single().feed)
        }

    @Test
    fun `a pinned feed leads the row and opens first`() =
        runBrowseTest(sources = listOf(testInstalled(id = SOURCE_ID, pinnedFeedIds = listOf("random"))), feeds = feeds) {
            assertEquals(listOf("random", "popular", "latest"), chipIds(state))
            assertEquals(listOf(true, false, false), state.feeds.map { it.pinned })
            assertEquals("random", state.selectedFeedId)
            assertEquals("random", client.searches.single().feed)
        }

    @Test
    fun `pinned feeds keep the most recently pinned first`() =
        runBrowseTest(sources = listOf(testInstalled(id = SOURCE_ID, pinnedFeedIds = listOf("random", "popular"))), feeds = feeds) {
            assertEquals(listOf("random", "popular", "latest"), chipIds(state))
        }

    @Test
    fun `a pinned feed the source does not declare is ignored`() =
        runBrowseTest(sources = listOf(testInstalled(id = SOURCE_ID, pinnedFeedIds = listOf("gone", "latest"))), feeds = feeds) {
            assertEquals(listOf("latest", "popular", "random"), chipIds(state))
        }

    @Test
    fun `a feed id the source repeats is listed once with its first entry`() =
        runBrowseTest(
            feeds = listOf(SourceFeed("popular", "Popular"), SourceFeed("popular", "Popular again"), SourceFeed("latest", "Latest")),
        ) {
            assertEquals(listOf(FeedChip("popular", "Popular", false), FeedChip("latest", "Latest", false)), state.feeds)
        }

    @Test
    fun `a pin of a feed the source repeats still lists it once`() =
        runBrowseTest(
            sources = listOf(testInstalled(id = SOURCE_ID, pinnedFeedIds = listOf("latest", "latest"))),
            feeds = listOf(SourceFeed("popular", "Popular"), SourceFeed("latest", "Latest"), SourceFeed("latest", "Latest again")),
        ) {
            assertEquals(listOf("latest", "popular"), chipIds(state))
        }

    @Test
    fun `selecting a feed asks it from the first page and replaces the grid`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.LoadMore)
            assertEquals(40, state.items.size)

            send(SourceBrowseEvent.SelectFeed("latest"))

            assertEquals("latest", state.selectedFeedId)
            assertEquals("latest", client.searches.last().feed)
            assertNull(client.searches.last().metadata)
            assertEquals(titlesOf(0).map { it.mangaId }, shownIds)
            assertEquals(1, state.paging.pagesLoaded)
        }

    @Test
    fun `selecting the feed that is selected or one the source does not declare changes nothing`() =
        runBrowseTest(feeds = feeds) {
            val before = state

            send(SourceBrowseEvent.SelectFeed("popular"))
            send(SourceBrowseEvent.SelectFeed("nothing"))

            assertSame(before, state)
            assertEquals(1, client.searches.size)
        }

    @Test
    fun `pinning a feed goes through the repository and the chips reorder`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.TogglePinFeed("random"))

            assertEquals(listOf("random"), installed.get(SOURCE_ID)?.pinnedFeedIds)
            assertEquals(listOf("random", "popular", "latest"), chipIds(state))
            assertEquals("popular", state.selectedFeedId)
            assertEquals(1, client.searches.size)

            send(SourceBrowseEvent.TogglePinFeed("random"))

            assertEquals(emptyList(), installed.get(SOURCE_ID)?.pinnedFeedIds)
            assertEquals(listOf("popular", "latest", "random"), chipIds(state))
        }

    @Test
    fun `the latest pinned feed goes first`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.TogglePinFeed("latest"))
            send(SourceBrowseEvent.TogglePinFeed("random"))

            assertEquals(listOf("random", "latest", "popular"), chipIds(state))
        }

    @Test
    fun `pinning a feed the source does not declare writes nothing`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.TogglePinFeed("nothing"))

            assertEquals(emptyList(), installed.get(SOURCE_ID)?.pinnedFeedIds)
        }

    @Test
    fun `a source with two media gets the switch and asks comics first`() =
        runBrowseTest(sources = listOf(testInstalled(id = SOURCE_ID, medium = SourceMedium.Both))) {
            assertTrue(state.showMediumToggle)
            assertEquals(SourceMedium.Comics, state.medium)
            assertEquals(SourceMedium.Comics, client.searches.single().medium)
        }

    @Test
    fun `choosing novels asks the novel catalog from the first page`() =
        runBrowseTest(sources = listOf(testInstalled(id = SOURCE_ID, medium = SourceMedium.Both))) {
            send(SourceBrowseEvent.LoadMore)

            send(SourceBrowseEvent.SelectMedium(SourceMedium.Novel))

            assertEquals(SourceMedium.Novel, state.medium)
            assertEquals(SourceMedium.Novel, client.searches.last().medium)
            assertNull(client.searches.last().metadata)
            assertEquals(titlesOf(0).map { it.mangaId }, shownIds)

            send(SourceBrowseEvent.SelectMedium(SourceMedium.Comics))

            assertEquals(SourceMedium.Comics, client.searches.last().medium)
        }

    @Test
    fun `choosing the medium that is chosen sends nothing`() =
        runBrowseTest(sources = listOf(testInstalled(id = SOURCE_ID, medium = SourceMedium.Both))) {
            send(SourceBrowseEvent.SelectMedium(SourceMedium.Comics))

            assertEquals(1, client.searches.size)
        }

    @Test
    fun `choosing both is ignored and sends no request`() =
        runBrowseTest(sources = listOf(testInstalled(id = SOURCE_ID, medium = SourceMedium.Both))) {
            val before = state

            send(SourceBrowseEvent.SelectMedium(SourceMedium.Both))

            assertSame(before, state)
            assertEquals(1, client.searches.size)
        }

    @Test
    fun `a source with one medium has no switch and sends no medium`() {
        for (medium in listOf(SourceMedium.Comics, SourceMedium.Novel)) {
            runBrowseTest(sources = listOf(testInstalled(id = SOURCE_ID, medium = medium))) {
                assertFalse(state.showMediumToggle)
                assertNull(client.searches.single().medium)

                val before = state
                send(SourceBrowseEvent.SelectMedium(SourceMedium.Novel))
                send(SourceBrowseEvent.SelectMedium(SourceMedium.Both))

                assertSame(before, state)
                assertEquals(1, client.searches.size)
                assertNull(client.searches.single().medium)
            }
        }
    }

    @Test
    fun `the next pages carry the request the first page began with`() =
        runBrowseTest(feeds = feeds) {
            send(SourceBrowseEvent.SelectFeed("latest"))
            send(SourceBrowseEvent.LoadMore)
            send(SourceBrowseEvent.LoadMore)

            val last = client.searches.takeLast(3)
            assertEquals(listOf("latest", "latest", "latest"), last.map { it.feed })
            assertEquals(listOf(null, """{"p":1}""", """{"p":2}"""), last.map { it.metadata })
        }

    @Test
    fun `the chips are known while the first page is still loading`() =
        runBrowseTest(feeds = feeds, settle = false) {
            val gate = CompletableDeferred<Unit>()
            client.holdSearchesUntil(gate)
            settle()

            assertEquals(listOf("popular", "latest", "random"), chipIds(state))
            assertEquals("popular", state.selectedFeedId)
            assertTrue(state.paging.isLoading)
            assertTrue(state.items.isEmpty())

            gate.complete(Unit)
            settle()

            assertEquals(20, state.items.size)
        }
}
