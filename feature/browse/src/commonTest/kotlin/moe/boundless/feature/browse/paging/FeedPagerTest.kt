package moe.boundless.feature.browse.paging

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.tracing.NoTracer
import moe.boundless.data.testing.testManga
import moe.boundless.feature.browse.TitleCard
import moe.boundless.feature.browse.pagesOf
import moe.boundless.feature.browse.titlesOf
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The pager on its own, with a mapper that counts, over a fetch that serves as many pages as it is asked for. */
@OptIn(ExperimentalCoroutinesApi::class)
class FeedPagerTest {
    private class Harness(
        scope: TestScope,
        private val pages: Int = 500,
        size: Int = 20,
        rating: ContentRating? = null,
    ) {
        val mapped = mutableListOf<String>()
        var changes = 0
        var asked = 0
        private val dispatcher = StandardTestDispatcher(scope.testScheduler)
        private val cards = titleCardMapper("src")
        private val served = pagesOf(pages, size, rating)
        val fetch: PageFetch = { cursor ->
            asked += 1
            val index = cursor?.substringAfter("\"p\":")?.substringBefore('}')?.toInt() ?: 0
            Outcome.Success(SourceSearchPage(served[index], if (index + 1 < pages) """{"p":${index + 1}}""" else null))
        }
        val pager =
            FeedPager(
                scope = scope,
                lane = dispatcher,
                clock = FakeClock(),
                tracer = NoTracer,
                mapTitle = { title, blurred ->
                    mapped += title.id
                    cards(title, blurred)
                },
                onChanged = { changes += 1 },
            )
        private val scheduler = scope.testScheduler

        fun settle() = scheduler.advanceUntilIdle()

        fun loadPages(count: Int) {
            repeat(count) {
                pager.loadMore()
                settle()
            }
        }
    }

    private fun gate(
        mature: ContentAction = ContentAction.Show,
        signedIn: Boolean = true,
    ) = TitleGate(ContentRules(ContentSettings(matureAction = mature), signedIn = signedIn), null)

    @Test
    fun `each title is mapped exactly once across 400 pages`() =
        runTest {
            val h = Harness(this)
            h.pager.reset(gate(), h.fetch)
            h.settle()

            h.loadPages(450)

            assertEquals(400, h.asked)
            assertEquals(8000, h.mapped.size)
            assertEquals(8000, h.mapped.toSet().size)
            assertEquals(8000, h.pager.items.size)
            assertEquals(400, h.pager.paging.pagesLoaded)
            assertTrue(h.pager.paging.endReached)
        }

    @Test
    fun `a title the rules hide is never mapped`() =
        runTest {
            val h = Harness(this, pages = 3, rating = ContentRating.Restricted)
            h.pager.reset(gate(), h.fetch)
            h.settle()

            assertTrue(h.mapped.isEmpty())
            assertTrue(h.pager.items.isEmpty())
        }

    @Test
    fun `a rule change that decides differently maps the shown titles once more`() =
        runTest {
            val h = Harness(this, pages = 5, rating = ContentRating.Mature)
            h.pager.reset(gate(), h.fetch)
            h.settle()
            h.loadPages(2)
            assertEquals(60, h.mapped.size)

            h.pager.regate(gate(mature = ContentAction.Blur))

            assertEquals(120, h.mapped.size)
            assertTrue(h.pager.items.all { it.coverBlurred })
            assertEquals(60, h.pager.items.size)
        }

    @Test
    fun `a rule change that decides nothing differently maps nothing`() =
        runTest {
            val h = Harness(this, pages = 5)
            h.pager.reset(TitleGate(ContentRules(signedIn = true), null), h.fetch)
            h.settle()
            val items = h.pager.items

            h.pager.regate(TitleGate(ContentRules(ContentSettings(showAdultSources = true), signedIn = true), null))

            assertSame(items, h.pager.items)
            assertEquals(20, h.mapped.size)
        }

    @Test
    fun `a page is mapped for the titles it adds and not for the ones before`() =
        runTest {
            val h = Harness(this, pages = 5)
            h.pager.reset(gate(), h.fetch)
            h.settle()

            h.loadPages(1)

            assertEquals(40, h.mapped.size)
            assertEquals(titlesOf(1).map { it.mangaId }, h.mapped.takeLast(20))
        }

    @Test
    fun `the published list is a new list for every page and the old one is not changed`() =
        runTest {
            val h = Harness(this, pages = 5)
            h.pager.reset(gate(), h.fetch)
            h.settle()
            val first: List<TitleCard> = h.pager.items

            h.loadPages(1)

            assertEquals(20, first.size)
            assertEquals(40, h.pager.items.size)
        }

    @Test
    fun `a pager that was never started or was stopped asks for nothing`() =
        runTest {
            val h = Harness(this, pages = 5)
            h.pager.loadMore()
            h.pager.continueLoading()
            h.settle()
            assertEquals(0, h.asked)

            h.pager.reset(gate(), h.fetch)
            h.settle()
            h.pager.stop()
            h.pager.loadMore()
            h.pager.continueLoading()
            h.settle()

            assertEquals(1, h.asked)
            assertTrue(h.pager.items.isEmpty())
            assertFalse(h.pager.paging.isLoading)
        }

    @Test
    fun `a stopped pager forgets the page that was on its way`() =
        runTest {
            val h = Harness(this, pages = 5)
            h.pager.reset(gate(), h.fetch)
            assertTrue(h.pager.paging.isLoading)

            h.pager.stop()
            h.settle()

            assertTrue(h.pager.items.isEmpty())
            assertEquals(0, h.pager.paging.pagesLoaded)
        }

    @Test
    fun `an answer under an older generation is dropped even when the fetch ignores cancellation`() =
        runTest {
            var resume: ((Outcome<SourceSearchPage>) -> Unit)? = null
            val stubborn: PageFetch = { suspendCoroutine { continuation -> resume = { continuation.resume(it) } } }
            val h = Harness(this, pages = 5)
            h.pager.reset(gate(), stubborn)
            h.settle()
            h.pager.reset(gate(), h.fetch)
            h.settle()

            checkNotNull(resume)(Outcome.Success(SourceSearchPage(listOf(testManga("stale")), null)))
            h.settle()

            assertEquals(titlesOf(0).map { it.mangaId }, h.pager.items.map { it.mangaId })
            assertEquals(1, h.pager.paging.pagesLoaded)
            assertFalse(h.pager.paging.endReached)
        }

    @Test
    fun `every change that the screen shows is announced`() =
        runTest {
            val h = Harness(this, pages = 5)

            h.pager.reset(gate(), h.fetch)
            val afterReset = h.changes
            h.settle()

            assertTrue(afterReset >= 1)
            assertTrue(h.changes > afterReset)
        }
}
