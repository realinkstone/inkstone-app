package moe.boundless.feature.browse

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The table of design section 6.1, rule by rule. */
class SourceBrowsePagingTest {
    private fun cursor(page: Int) = """{"p":$page}"""

    @Test
    fun `the first page publishes its cards and the paging numbers`() =
        runBrowseTest {
            assertEquals(titlesOf(0).map { it.mangaId }, shownIds)
            assertEquals(1, state.paging.pagesLoaded)
            assertFalse(state.paging.isLoading)
            assertFalse(state.paging.isReplacing)
            assertFalse(state.paging.endReached)
            assertFalse(state.paging.autoFillStopped)
            assertNull(state.emptyReason)
            assertNull(state.error)
        }

    @Test
    fun `a page of 120 titles publishes 120 cards in one state`() =
        runBrowseTest(pages = listOf(titlesOf(0, size = 120)), settle = false) {
            val states = recordStates()

            settle()

            assertEquals(120, state.items.size)
            assertEquals(listOf(0, 120), states.map { it.items.size }.distinct())
            assertTrue(state.paging.endReached)
        }

    @Test
    fun `a title becomes a card with its cover status and counts`() =
        runBrowseTest(
            pages =
                listOf(
                    listOf(
                        testManga(
                            mangaId = "m1",
                            title = "One",
                            image = "https://cdn.example.com/1.jpg",
                            headers = mapOf("Referer" to "https://example.com"),
                            chapterCount = 12,
                            status = "ONGOING",
                            contentRating = ContentRating.Unknown,
                        ),
                        testManga(mangaId = "m2", title = "Two", image = null, completed = true),
                        testManga(mangaId = "m3", title = "Three", image = "  "),
                    ),
                ),
        ) {
            val (one, two, three) = state.items

            assertEquals("One", one.title)
            assertEquals("https://cdn.example.com/1.jpg", one.cover?.url)
            assertEquals(SOURCE_ID, one.cover?.sourceId)
            assertEquals(mapOf("Referer" to "https://example.com"), one.cover?.headers)
            assertEquals(12, one.chapterCount)
            assertEquals(MangaStatus.Ongoing, one.status)
            assertEquals(ContentRating.Unknown, one.rating)
            assertFalse(one.coverBlurred)
            assertNull(two.cover)
            assertEquals(MangaStatus.Completed, two.status)
            assertNull(two.rating)
            assertNull(two.chapterCount)
            assertNull(three.cover)
        }

    @Test
    fun `loading more asks the next page with the cursor handed back untouched`() =
        runBrowseTest {
            send(SourceBrowseEvent.LoadMore)

            assertEquals(cursor(1), client.searches.last().metadata)
            assertEquals(40, state.items.size)
            assertEquals(2, state.paging.pagesLoaded)

            send(SourceBrowseEvent.LoadMore)

            assertEquals(cursor(2), client.searches.last().metadata)
            assertEquals(60, state.items.size)
        }

    @Test
    fun `only one page is in flight at a time`() =
        runBrowseTest {
            val gate = CompletableDeferred<Unit>()
            client.holdSearchesUntil(gate)

            viewModel.onEvent(SourceBrowseEvent.LoadMore)
            viewModel.onEvent(SourceBrowseEvent.LoadMore)
            viewModel.onEvent(SourceBrowseEvent.ContinueLoading)
            settle()

            assertEquals(2, client.searches.size)
            assertTrue(state.paging.isLoading)
            assertFalse(state.paging.isReplacing)

            gate.complete(Unit)
            settle()

            assertEquals(2, client.searches.size)
            assertEquals(40, state.items.size)
        }

    @Test
    fun `loading more after the end does nothing`() =
        runBrowseTest(pages = pagesOf(2)) {
            send(SourceBrowseEvent.LoadMore)
            assertTrue(state.paging.endReached)
            val searchesBefore = client.searches.size

            send(SourceBrowseEvent.LoadMore)
            send(SourceBrowseEvent.ContinueLoading)

            assertEquals(searchesBefore, client.searches.size)
        }

    @Test
    fun `a title the source repeats is shown once`() =
        runBrowseTest(
            pages =
                listOf(
                    listOf(testManga("a"), testManga("b"), testManga("a")),
                    listOf(testManga("b"), testManga("c")),
                ),
        ) {
            send(SourceBrowseEvent.LoadMore)

            assertEquals(listOf("a", "b", "c"), shownIds)
        }

    @Test
    fun `a page that repeats everything ends the feed`() =
        runBrowseTest {
            client.searchHandler = { Outcome.Success(SourceSearchPage(titlesOf(0), cursor(1))) }

            send(SourceBrowseEvent.LoadMore)

            assertEquals(2, client.searches.size)
            assertTrue(state.paging.endReached)
            assertEquals(20, state.items.size)

            send(SourceBrowseEvent.LoadMore)

            assertEquals(2, client.searches.size)
        }

    @Test
    fun `a page without a cursor ends the feed`() =
        runBrowseTest(pages = pagesOf(1)) {
            assertTrue(state.paging.endReached)
            assertNull(state.emptyReason)
        }

    @Test
    fun `a source that answers nothing is no results`() =
        runBrowseTest(pages = listOf(emptyList())) {
            assertTrue(state.items.isEmpty())
            assertEquals(EmptyReason.NoResults, state.emptyReason)
            assertTrue(state.paging.endReached)
            assertNull(state.error)
        }

    @Test
    fun `five empty pages in a row stop the automatic loading`() =
        runBrowseTest(pages = null) {
            client.searchHandler = { Outcome.Success(SourceSearchPage(emptyList(), cursor(1))) }
            send(SourceBrowseEvent.Refresh)

            assertEquals(5, client.searches.size - 1)
            assertEquals(EmptyReason.NoResults, state.emptyReason)
            assertFalse(state.paging.endReached)
            assertFalse(state.paging.isLoading)
            assertFalse(state.paging.autoFillStopped)
        }

    @Test
    fun `empty pages load on by themselves until a title comes`() =
        runBrowseTest(pages = listOf(emptyList(), emptyList(), titlesOf(2))) {
            assertEquals(3, client.searches.size)
            assertEquals(20, state.items.size)
            assertNull(state.emptyReason)
        }

    @Test
    fun `an empty page after titles are shown does not load on`() =
        runBrowseTest(pages = listOf(titlesOf(0), emptyList(), titlesOf(2))) {
            assertEquals(1, client.searches.size)

            send(SourceBrowseEvent.LoadMore)
            assertEquals(2, client.searches.size)
            assertEquals(20, state.items.size)

            send(SourceBrowseEvent.LoadMore)
            assertEquals(40, state.items.size)
        }

    @Test
    fun `pages hidden by the content rules stop the automatic loading after three and load more asks three again`() =
        runBrowseTest(pages = null, settle = false) {
            client.serveEndlessly(rating = ContentRating.Restricted)
            settle()

            assertEquals(3, client.searches.size)
            assertTrue(state.items.isEmpty())
            assertTrue(state.paging.autoFillStopped)
            assertEquals(EmptyReason.AllHidden, state.emptyReason)
            assertFalse(state.paging.isLoading)

            send(SourceBrowseEvent.ContinueLoading)

            assertEquals(6, client.searches.size)
            assertTrue(state.paging.autoFillStopped)

            send(SourceBrowseEvent.ContinueLoading)

            assertEquals(9, client.searches.size)
        }

    @Test
    fun `a shown title after hidden pages clears the count`() =
        runBrowseTest(
            pages =
                listOf(
                    titlesOf(0, rating = ContentRating.Restricted),
                    titlesOf(1, rating = ContentRating.Restricted),
                    titlesOf(2),
                    titlesOf(3, rating = ContentRating.Restricted),
                ),
        ) {
            assertEquals(3, client.searches.size)
            assertEquals(20, state.items.size)
            assertFalse(state.paging.autoFillStopped)
            assertNull(state.emptyReason)
        }

    @Test
    fun `hidden pages do not stop a reader who scrolls once something is shown`() =
        runBrowseTest(pages = null, settle = false) {
            var served = 0
            client.searchHandler = {
                val page = served++
                val rating = if (page == 0) null else ContentRating.Restricted
                Outcome.Success(SourceSearchPage(titlesOf(page, rating = rating), cursor(page + 1)))
            }
            settle()

            repeat(6) { send(SourceBrowseEvent.LoadMore) }

            assertEquals(7, client.searches.size)
            assertEquals(20, state.items.size)
            assertFalse(state.paging.autoFillStopped)
        }

    @Test
    fun `a failed page keeps the cards and shows the error as a footer`() =
        runBrowseTest {
            client.searchHandler = { Outcome.Failure(AppError.Network("offline")) }

            send(SourceBrowseEvent.LoadMore)

            assertEquals("offline", state.error?.message)
            assertEquals(ErrorKind.Network, state.error?.kind)
            assertEquals(20, state.items.size)
            assertFalse(state.paging.isLoading)
            assertNull(state.emptyReason)
        }

    @Test
    fun `scrolling does not retry a failed page for four seconds`() =
        runBrowseTest {
            val serve = client.searchHandler
            client.searchHandler = { Outcome.Failure(AppError.Network("offline")) }
            send(SourceBrowseEvent.LoadMore)
            assertEquals(2, client.searches.size)

            repeat(6) { send(SourceBrowseEvent.LoadMore) }
            assertEquals(2, client.searches.size)

            clock.advance(3900.milliseconds)
            send(SourceBrowseEvent.LoadMore)
            assertEquals(2, client.searches.size)

            clock.advance(200.milliseconds)
            client.searchHandler = serve
            send(SourceBrowseEvent.LoadMore)

            assertEquals(3, client.searches.size)
            assertNull(state.error)
            assertEquals(40, state.items.size)
        }

    @Test
    fun `a second failure starts the cooldown again`() =
        runBrowseTest {
            client.searchHandler = { Outcome.Failure(AppError.Network("offline")) }
            send(SourceBrowseEvent.LoadMore)
            clock.advance(5.seconds)
            send(SourceBrowseEvent.LoadMore)
            assertEquals(3, client.searches.size)

            send(SourceBrowseEvent.LoadMore)

            assertEquals(3, client.searches.size)
        }

    @Test
    fun `continue loading is allowed inside the cooldown and clears the error`() =
        runBrowseTest {
            val serve = client.searchHandler
            client.searchHandler = { Outcome.Failure(AppError.Network("offline")) }
            send(SourceBrowseEvent.LoadMore)
            client.searchHandler = serve

            send(SourceBrowseEvent.ContinueLoading)

            assertEquals(3, client.searches.size)
            assertNull(state.error)
            assertEquals(40, state.items.size)
        }

    @Test
    fun `the error is gone as soon as the retry starts`() =
        runBrowseTest {
            client.searchHandler = { Outcome.Failure(AppError.Network("offline")) }
            send(SourceBrowseEvent.LoadMore)
            assertEquals("offline", state.error?.message)
            val gate = CompletableDeferred<Unit>()
            client.holdSearchesUntil(gate)

            send(SourceBrowseEvent.ContinueLoading)

            assertNull(state.error)
            assertTrue(state.paging.isLoading)
        }

    @Test
    fun `a failed first page is a full screen error and retry loads the first page`() =
        runBrowseTest(pages = null, settle = false) {
            val serve = pagesOf(2)
            var attempts = 0
            client.searchHandler = {
                if (attempts++ ==
                    0
                ) {
                    Outcome.Failure(AppError.Http(503, "Server busy"))
                } else {
                    Outcome.Success(SourceSearchPage(serve[0], cursor(1)))
                }
            }
            settle()

            assertEquals("Server busy", state.error?.message)
            assertEquals(ErrorKind.Http, state.error?.kind)
            assertTrue(state.items.isEmpty())
            assertNull(state.emptyReason)
            assertFalse(state.paging.isLoading)

            send(SourceBrowseEvent.ContinueLoading)

            assertNull(state.error)
            assertEquals(20, state.items.size)
            assertNull(client.searches.last().metadata)
        }

    @Test
    fun `a source that cannot be loaded is an error and retry asks again`() =
        runBrowseTest(settle = false) {
            runtime.loadFailures[SOURCE_ID] = AppError.Source("will not load")
            settle()

            assertEquals("will not load", state.error?.message)
            assertTrue(client.searches.isEmpty())
            assertTrue(state.feeds.isEmpty())

            runtime.loadFailures.clear()
            send(SourceBrowseEvent.ContinueLoading)

            assertNull(state.error)
            assertEquals(20, state.items.size)
        }

    @Test
    fun `a reset forgets the failure and its cooldown`() =
        runBrowseTest {
            val serve = client.searchHandler
            client.searchHandler = { Outcome.Failure(AppError.Network("offline")) }
            send(SourceBrowseEvent.LoadMore)
            client.searchHandler = serve

            send(SourceBrowseEvent.Search("naruto"))

            assertNull(state.error)
            assertEquals(20, state.items.size)
        }

    @Test
    fun `refreshing empties the response cache once and starts at the first page`() =
        runBrowseTest {
            send(SourceBrowseEvent.LoadMore)
            assertEquals(0, cache.invalidations)

            send(SourceBrowseEvent.Refresh)

            assertEquals(1, cache.invalidations)
            assertNull(client.searches.last().metadata)
            assertEquals(titlesOf(0).map { it.mangaId }, shownIds)
            assertEquals(1, state.paging.pagesLoaded)
        }

    @Test
    fun `refreshing cancels the page in flight`() =
        runBrowseTest {
            val gate = CompletableDeferred<Unit>()
            client.holdSearchesUntil(gate)
            viewModel.onEvent(SourceBrowseEvent.LoadMore)
            settle()
            assertTrue(state.paging.isLoading)

            gate.complete(Unit)
            viewModel.onEvent(SourceBrowseEvent.Refresh)
            settle()

            assertEquals(20, state.items.size)
            assertEquals(1, state.paging.pagesLoaded)
        }

    @Test
    fun `refreshing shows the grid as replacing until the first page lands`() =
        runBrowseTest {
            val gate = CompletableDeferred<Unit>()
            client.holdSearchesUntil(gate)

            send(SourceBrowseEvent.Refresh)

            assertTrue(state.paging.isLoading)
            assertTrue(state.paging.isReplacing)
            assertTrue(state.items.isEmpty())
            assertNull(state.emptyReason)

            gate.complete(Unit)
            settle()

            assertFalse(state.paging.isReplacing)
            assertEquals(20, state.items.size)
        }

    @Test
    fun `at most 400 pages of a feed are ever loaded`() =
        runBrowseTest(pages = pagesOf(500)) {
            repeat(450) { send(SourceBrowseEvent.LoadMore) }

            assertEquals(400, client.searches.size)
            assertEquals(400, state.paging.pagesLoaded)
            assertTrue(state.paging.endReached)
            assertEquals(8000, state.items.size)
            assertEquals(8000, shownIds.toSet().size)
            assertNull(state.error)
        }

    @Test
    fun `the first page and the next pages are traced`() =
        runBrowseTest {
            send(SourceBrowseEvent.LoadMore)

            assertEquals(
                listOf(
                    "begin screen.browse.firstPage",
                    "end screen.browse.firstPage",
                    "begin screen.browse.nextPage",
                    "end screen.browse.nextPage",
                ),
                tracer.events,
            )
        }

    @Test
    fun `a page that is cancelled still ends its span`() =
        runBrowseTest {
            val gate = CompletableDeferred<Unit>()
            client.holdSearchesUntil(gate)
            send(SourceBrowseEvent.LoadMore)
            assertEquals(3, tracer.events.size)

            send(SourceBrowseEvent.Search("naruto"))

            assertEquals(
                tracer.events.count { it.startsWith("begin ") },
                tracer.events.count { it.startsWith("end ") } + 1,
            )
            gate.complete(Unit)
            settle()
            assertEquals(
                tracer.events.count { it.startsWith("begin ") },
                tracer.events.count { it.startsWith("end ") },
            )
        }

    @Test
    fun `the first page of every run is traced as a first page`() =
        runBrowseTest {
            send(SourceBrowseEvent.Search("naruto"))

            assertEquals(listOf("screen.browse.firstPage", "screen.browse.firstPage"), tracer.begun)
        }

    @Test
    fun `the paging work runs on the default lane`() =
        runBrowseTest {
            assertTrue(defaultLane.dispatched > 0)
        }

    @Test
    fun `opening a title asks the navigation layer to open its series`() =
        runBrowseTest {
            send(SourceBrowseEvent.OpenTitle("p0i3"))

            val request = state.navRequest
            assertEquals(
                SourceBrowseDestination.OpenSeries(
                    moe.boundless.core.model
                        .SeriesRef(SOURCE_ID, "p0i3"),
                ),
                request?.destination,
            )

            send(SourceBrowseEvent.NavHandled(checkNotNull(request).id + 1))
            assertEquals(request, state.navRequest)

            send(SourceBrowseEvent.NavHandled(request.id))
            assertNull(state.navRequest)
        }

    @Test
    fun `opening the same title twice is two requests`() =
        runBrowseTest {
            send(SourceBrowseEvent.OpenTitle("p0i3"))
            val first = checkNotNull(state.navRequest)
            send(SourceBrowseEvent.NavHandled(first.id))

            send(SourceBrowseEvent.OpenTitle("p0i3"))

            assertTrue(checkNotNull(state.navRequest).id != first.id)
        }

    @Test
    fun `opening a title that is not in the grid asks nothing`() =
        runBrowseTest {
            send(SourceBrowseEvent.OpenTitle("nothing"))

            assertNull(state.navRequest)
        }
}
