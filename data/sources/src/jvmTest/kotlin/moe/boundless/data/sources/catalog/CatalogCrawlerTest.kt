package moe.boundless.data.sources.catalog

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.fakes.FakeSourceRuntime
import moe.boundless.data.sources.fakes.installedSource
import moe.boundless.data.sources.http.RateLaneStatus
import moe.boundless.data.sources.http.RateLaneStatuses
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.ImmediateDispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** The background build of the merged catalogue over the production schema and a scripted source, in virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class CatalogCrawlerTest {
    private class Call(
        val sourceId: String,
        val feed: String,
        val cursor: String?,
        val medium: SourceMedium?,
        val at: Long,
    )

    private class Calls {
        val all = mutableListOf<Call>()
        var inFlight = 0
        var peak = 0

        fun deep(): List<Call> = all.filter { it.cursor != null }

        fun of(sourceId: String): List<Call> = all.filter { it.sourceId == sourceId }
    }

    private class Scripted(
        override val sourceId: String,
        override val feeds: List<SourceFeed>,
        private val calls: Calls,
        private val now: () -> Long,
        private val handler: suspend (SourceSearchQuery) -> Outcome<SourceSearchPage>,
    ) : SourceClient {
        override suspend fun search(query: SourceSearchQuery): Outcome<SourceSearchPage> {
            calls.all += Call(sourceId, query.feed, query.metadata, query.medium, now())
            calls.inFlight += 1
            calls.peak = maxOf(calls.peak, calls.inFlight)
            try {
                return handler(query)
            } finally {
                calls.inFlight -= 1
            }
        }

        override suspend fun similarTo(
            manga: SourceManga,
            feed: String,
            limit: Int,
        ): Outcome<List<SourceManga>> = Outcome.Success(emptyList())

        override suspend fun details(mangaId: String): Outcome<SourceManga> = Outcome.Failure(AppError.NotFound("none"))

        override suspend fun chapters(mangaId: String): Outcome<List<SourceChapter>> = Outcome.Failure(AppError.NotFound("none"))

        override suspend fun chapterDates(mangaId: String): Outcome<ChapterDates?> = Outcome.Success(null)

        override suspend fun chapterPages(
            mangaId: String,
            chapterId: String,
            bypassCache: Boolean,
        ): Outcome<ChapterContent> = Outcome.Failure(AppError.NotFound("none"))
    }

    // Counts the clients asked for per source and, past a limit, answers with a failure, which the crawl meets with a backoff: a crawl
    // that spins ends as a failed assertion and not as a test that never returns.
    private class CountingRuntime(
        private val inner: SourceRuntime,
    ) : SourceRuntime by inner {
        val asked = HashMap<String, Int>()

        override suspend fun clientFor(sourceId: String): Outcome<SourceClient> {
            val count = (asked[sourceId] ?: 0) + 1
            asked[sourceId] = count
            if (count > 5_000) return Outcome.Failure(AppError.NotFound("the crawl is spinning"))
            return inner.clientFor(sourceId)
        }
    }

    private class PausedLanes : RateLaneStatuses {
        val until = HashMap<String, Instant>()

        override fun statusOf(sourceId: String): RateLaneStatus =
            object : RateLaneStatus {
                override val isPaced = false
                override val declaredInterval: Duration = Duration.ZERO
                override val pausedUntil: Instant? = until[sourceId]
                override val strikes = 0
                override val nextFreeAt: Instant? = null
            }
    }

    private class World(
        val test: TestScope,
        sources: List<InstalledSource>,
    ) {
        val start = 1_700_000_000_000L
        val clock =
            object : Clock {
                override fun now(): Instant = Instant.fromEpochMilliseconds(start + test.testScheduler.currentTime)
            }
        val database = BoundlessDatabase(createInMemoryDriver())
        val store = SqlCatalogStore(database, ImmediateDispatchers, InMemoryErrorLog(), clock)
        val runtime = FakeSourceRuntime()
        val calls = Calls()
        val lanes = PausedLanes()
        val installed = MutableStateFlow(sources)
        val rules = MutableStateFlow(ContentRules())
        val whole = MutableStateFlow(true)
        val front = MutableStateFlow(true)

        fun elapsed(): Long = test.testScheduler.currentTime

        /** A source whose feeds hold [pages] pages each, three titles a page; the last page has no cursor. */
        fun serve(
            id: String,
            pages: Map<String, Int>,
            latency: Duration = Duration.ZERO,
            hang: (SourceSearchQuery) -> Boolean = { false },
        ): Scripted {
            val client =
                Scripted(id, pages.keys.map { SourceFeed(it, it.replaceFirstChar(Char::uppercase)) }, calls, ::elapsed) { query ->
                    if (latency > Duration.ZERO) delay(latency)
                    if (hang(query)) awaitCancellation()
                    val count = pages[query.feed] ?: 1
                    val page = query.metadata?.let { cursorOf(it) } ?: 0
                    val titles = (0 until 3).map { manga("$id-${query.feed}-$page-$it", "$id ${query.feed} $page $it") }
                    Outcome.Success(SourceSearchPage(titles, if (page + 1 < count) cursor(page + 1) else null))
                }
            runtime.clients[id] = client
            return client
        }

        fun crawler(
            tuning: CrawlTuning = CrawlTuning(),
            scope: CoroutineScope = scope(),
            through: SourceRuntime = runtime,
        ): CatalogCrawler =
            CatalogCrawler(
                store = store,
                runtime = through,
                installed = installed,
                rules = rules,
                wholeCatalogue = whole,
                inFront = front,
                lanes = lanes,
                clock = clock,
                errorLog = InMemoryErrorLog(),
                scope = scope,
                tuning = tuning,
            ).also { it.start() }

        // A scope of its own that ends with the test, so a test can end a crawl and start another.
        fun scope(): CoroutineScope {
            val parent = test.backgroundScope.coroutineContext
            return CoroutineScope(parent.minusKey(Job) + SupervisorJob(parent[Job]))
        }

        fun run(duration: Duration) {
            test.testScheduler.advanceTimeBy(duration)
            test.testScheduler.runCurrent()
        }
    }

    private companion object {
        fun cursor(page: Int) = """{"p":$page}"""

        fun cursorOf(text: String): Int = text.substringAfter("\"p\":").substringBefore('}').toInt()

        fun manga(
            id: String,
            title: String,
        ) = SourceManga(
            mangaId = id,
            title = title,
            image = null,
            headers = null,
            summary = null,
            tags = emptyList(),
            chapterCount = null,
            completed = false,
            publisher = null,
            status = null,
            contentRating = null,
            medium = null,
            author = null,
            communityRating = null,
            volumesId = null,
        )
    }

    private fun world(
        vararg ids: String,
        block: suspend World.() -> Unit,
    ) = runTest {
        val world = World(this, ids.map { installedSource(it) })
        world.block()
    }

    @Test
    fun `a restart resumes from the cursor it kept`() =
        world("a") {
            serve("a", mapOf("all" to 6, "latest" to 1, "popular" to 1), hang = { it.feed == "all" && it.metadata == cursor(2) })
            val first = scope()
            crawler(scope = first)
            run(30.seconds)
            assertEquals(cursor(2), store.crawlRows().first { it.feedId == "all" }.cursor)
            first.cancel()
            val before = calls.all.size

            serve("a", mapOf("all" to 6, "latest" to 1, "popular" to 1))
            crawler()
            run(2.minutes)

            val resumed = calls.all.drop(before).first { it.feed == "all" }
            assertEquals(cursor(2), resumed.cursor)
            assertTrue(store.crawlRows().first { it.feedId == "all" }.exhausted)
        }

    @Test
    fun `a feed ends when a page has no next cursor`() =
        world("a") {
            serve("a", mapOf("all" to 3, "latest" to 1, "popular" to 1))
            crawler()
            run(2.minutes)

            val all = calls.of("a").filter { it.feed == "all" }
            assertEquals(listOf<String?>(null, cursor(1), cursor(2)), all.map { it.cursor })
            val row = store.crawlRows().first { it.feedId == "all" }
            assertTrue(row.exhausted)
            assertEquals(3, row.pages)
        }

    @Test
    fun `a feed ends at an empty page even with a cursor`() =
        world("a") {
            val client = serve("a", mapOf("all" to 9, "latest" to 1, "popular" to 1))
            runtime.clients["a"] =
                Scripted("a", client.feeds, calls, ::elapsed) { query ->
                    val page = query.metadata?.let { cursorOf(it) } ?: 0
                    val titles =
                        if (query.feed == "all" &&
                            page >= 2
                        ) {
                            emptyList()
                        } else {
                            listOf(manga("a-${query.feed}-$page", "t ${query.feed} $page"))
                        }
                    Outcome.Success(SourceSearchPage(titles, cursor(page + 1).takeIf { query.feed == "all" }))
                }
            crawler()
            run(2.minutes)

            val all = calls.of("a").filter { it.feed == "all" }
            assertEquals(3, all.size)
            assertTrue(store.crawlRows().first { it.feedId == "all" }.exhausted)
        }

    @Test
    fun `a feed ends after two pages in a row with nothing new`() =
        world("a") {
            val client = serve("a", mapOf("all" to 30, "latest" to 1, "popular" to 1))
            runtime.clients["a"] =
                Scripted("a", client.feeds, calls, ::elapsed) { query ->
                    val page = query.metadata?.let { cursorOf(it) } ?: 0
                    // From page 2 on, the source repeats page 1.
                    val shown = if (query.feed == "all" && page >= 2) 1 else page
                    val titles = (0 until 3).map { manga("a-${query.feed}-$shown-$it", "t ${query.feed} $shown $it") }
                    Outcome.Success(SourceSearchPage(titles, cursor(page + 1)))
                }
            crawler()
            run(2.minutes)

            val all = calls.of("a").filter { it.feed == "all" }
            // Pages 0 and 1 are new, 2 and 3 bring nothing: the pass ends after page 3.
            assertEquals(4, all.size)
            assertTrue(store.crawlRows().first { it.feedId == "all" }.exhausted)
        }

    @Test
    fun `a feed ends at the page cap`() =
        world("a") {
            serve("a", mapOf("all" to 100, "latest" to 1, "popular" to 1))
            crawler(CrawlTuning(maxPages = 5))
            run(3.minutes)

            assertEquals(5, calls.of("a").count { it.feed == "all" })
            assertTrue(store.crawlRows().first { it.feedId == "all" }.exhausted)
        }

    @Test
    fun `a source gets a batch of eight pages and then the next source has its turn`() =
        world("a", "b") {
            serve("a", mapOf("all" to 40))
            serve("b", mapOf("all" to 40))
            crawler(CrawlTuning(workers = 1))
            run(3.minutes)

            val order = calls.deep().filter { it.feed == "all" }.map { it.sourceId }
            assertEquals(List(8) { "a" } + List(8) { "b" } + List(8) { "a" }, order.take(24))
        }

    @Test
    fun `never more than two sources are asked at once`() =
        world("a", "b", "c", "d", "e", "f") {
            for (id in listOf("a", "b", "c", "d", "e", "f")) serve(id, mapOf("all" to 4), latency = 2.seconds)
            crawler()
            run(10.minutes)

            assertEquals(2, calls.peak)
            assertTrue(calls.deep().isNotEmpty())
        }

    @Test
    fun `a source is spaced at least 1200 milliseconds between its pages`() =
        world("a", "b") {
            serve("a", mapOf("all" to 12))
            serve("b", mapOf("all" to 12))
            crawler()
            run(3.minutes)

            for (id in listOf("a", "b")) {
                val times = calls.of(id).map { it.at }
                assertTrue(times.size > 10)
                assertTrue(times.zipWithNext().all { (x, y) -> y - x >= 1200 }, "gaps of $id: ${times.zipWithNext { x, y -> y - x }}")
            }
        }

    @Test
    fun `a failing source is retried on a growing delay and never dropped`() =
        world("a", "ok") {
            var failing = true
            val client = serve("a", mapOf("all" to 2))
            runtime.clients["a"] =
                Scripted("a", client.feeds, calls, ::elapsed) { query ->
                    if (failing) {
                        Outcome.Failure(AppError.Network("down"))
                    } else {
                        Outcome.Success(SourceSearchPage(listOf(manga("a-${query.feed}", "Back Again")), null))
                    }
                }
            serve("ok", mapOf("all" to 2))
            crawler()
            run(40.hours)

            // An attempt is a call more than 10 seconds after the one before it.
            val starts = mutableListOf<Long>()
            var previous = -1L
            for (at in calls.of("a").map { it.at }) {
                if (previous < 0 || at - previous > 10_000) starts += at
                previous = at
            }
            val gaps = starts.zipWithNext { x, y -> ((y - x).milliseconds - 1200.milliseconds) }
            val expected = listOf(1.minutes, 5.minutes, 30.minutes, 2.hours, 12.hours, 12.hours)
            assertTrue(gaps.size >= expected.size, "attempts at $starts")
            expected.forEachIndexed { index, wait ->
                assertTrue((gaps[index] - wait).absoluteValue < 5.seconds, "gap $index was ${gaps[index]} for $wait")
            }
            assertTrue(store.crawlRows().first { it.sourceId == "a" && it.feedId == CrawlRow.FIRST_PAGES }.failures >= 6)

            failing = false
            run(13.hours)

            val row = store.crawlRows().first { it.sourceId == "a" && it.feedId == CrawlRow.FIRST_PAGES }
            assertEquals(0, row.failures)
            assertTrue(row.lastPageAt > 0)
            assertTrue(calls.of("ok").isNotEmpty())
        }

    @Test
    fun `a restricted source is fetched like any other, as Inkstone locks nothing`() =
        world {
            installed.value =
                listOf(
                    installedSource("open"),
                    installedSource("locked").copy(rating = SourceContentRating.Restricted),
                )
            serve("open", mapOf("all" to 2))
            serve("locked", mapOf("all" to 2))
            val crawler = crawler()
            run(5.minutes)

            assertTrue(calls.of("open").isNotEmpty())
            assertTrue(calls.of("locked").isNotEmpty())
            assertEquals(2, crawler.progress.value.sourcesTotal)
        }

    @Test
    fun `first pages fetched a few minutes ago are not fetched again after a restart`() =
        world("a") {
            whole.value = false
            serve("a", mapOf("all" to 4, "latest" to 3, "popular" to 3))
            val first = scope()
            crawler(scope = first)
            run(1.minutes)
            val kept = calls.all.size
            assertTrue(kept >= 2)
            first.cancel()

            crawler()
            run(10.minutes)
            assertEquals(kept, calls.all.size)

            run(30.minutes)
            assertTrue(calls.all.size > kept)
            assertTrue(calls.all.drop(kept).all { it.cursor == null })
        }

    @Test
    fun `a removed source leaves no titles tags or crawl rows`() =
        world("a", "b") {
            serve("a", mapOf("all" to 2))
            serve("b", mapOf("all" to 2))
            crawler()
            run(2.minutes)
            assertTrue(store.crawlRows().any { it.sourceId == "b" })
            assertTrue(store.count(CatalogFilter(setOf("b"))) > 0)

            installed.value = installed.value.filter { it.id == "a" }
            run(1.seconds)

            assertTrue(store.crawlRows().none { it.sourceId == "b" })
            assertEquals(0, store.count(CatalogFilter(setOf("b"))))
            assertTrue(store.count(CatalogFilter(setOf("a"))) > 0)
        }

    @Test
    fun `with Build Whole Catalogue off only the first pages are read`() =
        world("a") {
            whole.value = false
            serve("a", mapOf("all" to 9, "latest" to 9, "popular" to 9))
            crawler()
            run(10.minutes)

            assertTrue(calls.all.isNotEmpty())
            assertTrue(calls.all.all { it.cursor == null })
        }

    @Test
    fun `turning the setting off stops the deep crawl and on starts it again`() =
        world("a") {
            serve("a", mapOf("all" to 60, "latest" to 1, "popular" to 1))
            crawler()
            run(20.seconds)
            val running = calls.deep().size
            assertTrue(running > 0)

            whole.value = false
            run(1.seconds)
            val stopped = calls.all.size
            run(10.minutes)
            assertEquals(stopped, calls.all.size)

            whole.value = true
            run(1.minutes)
            assertTrue(calls.all.size > stopped)
        }

    @Test
    fun `nothing runs while the app is not in front`() =
        world("a") {
            front.value = false
            serve("a", mapOf("all" to 4))
            crawler()
            run(10.minutes)
            assertTrue(calls.all.isEmpty())

            front.value = true
            run(1.minutes)
            assertTrue(calls.all.isNotEmpty())

            val seen = calls.all.size
            front.value = false
            run(1.seconds)
            val held = calls.all.size
            run(5.minutes)
            assertEquals(held, calls.all.size)
            assertTrue(held >= seen)
        }

    @Test
    fun `a source whose lane is paused is skipped until it clears`() =
        world("a", "b") {
            serve("a", mapOf("all" to 3))
            serve("b", mapOf("all" to 3))
            lanes.until["a"] = clock.now() + 10.minutes
            crawler()
            run(5.minutes)

            assertTrue(calls.of("a").isEmpty())
            assertTrue(calls.of("b").isNotEmpty())

            run(6.minutes)
            assertTrue(calls.of("a").isNotEmpty())
        }

    @Test
    fun `a source installed later goes to the front of the line`() =
        world("a", "b") {
            serve("a", mapOf("all" to 60))
            serve("b", mapOf("all" to 60))
            crawler(CrawlTuning(workers = 1))
            run(30.seconds)
            serve("c", mapOf("all" to 60))
            val before = calls.all.size

            installed.value = installed.value + installedSource("c")
            run(5.seconds)

            assertEquals("c", calls.all[before].sourceId)
        }

    @Test
    fun `a source that holds both kinds is crawled for each kind`() =
        world {
            installed.value = listOf(installedSource("both").copy(medium = SourceMedium.Both))
            serve("both", mapOf("all" to 3))
            crawler()
            run(3.minutes)

            val mediums = calls.deep().map { it.medium }.toSet()
            assertEquals(setOf<SourceMedium?>(SourceMedium.Comics, SourceMedium.Novel), mediums)
            val keys = store.crawlRows().map { it.feedId }
            assertTrue("all|comics" in keys && "all|novel" in keys, "$keys")
        }

    @Test
    fun `a pull to refresh fetches the first pages again now`() =
        world("a") {
            whole.value = false
            serve("a", mapOf("all" to 3, "latest" to 3, "popular" to 3))
            val crawler = crawler()
            run(2.minutes)
            val before = calls.all.size

            crawler.refreshFirstPagesNow()
            run(1.minutes)

            assertTrue(calls.all.size > before)
        }

    @Test
    fun `progress counts titles and sources and ends idle`() =
        world("a", "b") {
            serve("a", mapOf("all" to 2))
            serve("b", mapOf("all" to 2))
            val crawler = crawler()
            run(1.seconds)
            assertTrue(crawler.progress.value.building)
            assertEquals(2, crawler.progress.value.sourcesTotal)

            run(5.minutes)

            val done = crawler.progress.value
            assertFalse(done.building)
            assertEquals(2, done.sourcesDone)
            assertTrue(done.titles > 0)
            assertTrue(done.deepPages > 0)
            assertNotNull(store.crawlRows().firstOrNull())
        }

    @Test
    fun `a feed the source stops declaring never keeps the crawl busy`() =
        world {
            installed.value = listOf(installedSource("a"), installedSource("b").copy(medium = SourceMedium.Both))
            serve("a", mapOf("all" to 2, "latest" to 1, "popular" to 1))
            serve("b", mapOf("all" to 2, "latest" to 1, "popular" to 1))
            val counting = CountingRuntime(runtime)
            val crawler = crawler(through = counting)
            run(5.minutes)
            assertTrue(store.crawlRows().filter { it.feedId != CrawlRow.FIRST_PAGES }.all { it.exhausted })

            // Both sources drop their popular feed. A week later its rows are due and no declared feed is.
            serve("a", mapOf("all" to 2, "latest" to 1))
            serve("b", mapOf("all" to 2, "latest" to 1))
            val before = counting.asked.toMap()
            run(8.days)

            // Over eight days a source's first pages are read about every half hour (384 turns) and its deep feeds once more at the end of
            // the week. A crawl that spins asks thousands of times, until the counting runtime stops it.
            for (id in listOf("a", "b")) {
                val asked = counting.asked.getValue(id) - before.getValue(id)
                assertTrue(asked < 450, "the crawl asked for the client of $id $asked times")
            }
            // The rows of the dropped feed were stamped when their week was up, so none is due, for each kind of a source with both.
            val dropped = store.crawlRows().filter { it.feedId.startsWith("popular") }
            assertEquals(setOf("popular", "popular|comics", "popular|novel"), dropped.map { it.feedId }.toSet())
            assertTrue(dropped.all { it.exhausted && it.lastPageAt - start >= 7.days.inWholeMilliseconds }, "$dropped")
            assertFalse(crawler.progress.value.building)
        }

    @Test
    fun `after the catalogue is cleared a restart reads it again from the first page`() =
        world("a") {
            serve("a", mapOf("all" to 3, "latest" to 1, "popular" to 1))
            val crawler = crawler()
            run(5.minutes)
            assertTrue(store.crawlRows().first { it.feedId == "all" }.exhausted)
            val before = calls.all.size

            store.clear()
            crawler.restart()
            run(5.minutes)

            val again = calls.all.drop(before)
            assertTrue(again.any { it.feed == "all" && it.cursor == null }, "${again.size} calls, none a first page of all")
            assertTrue(again.any { it.feed == "all" && it.cursor == cursor(2) })
            assertTrue(store.size() > 0)
            assertEquals(store.size(), crawler.progress.value.titles)
            assertFalse(crawler.progress.value.building)
        }

    @Test
    fun `an exhausted feed is read again after seven days`() =
        world("a") {
            serve("a", mapOf("all" to 2, "latest" to 1, "popular" to 1))
            crawler()
            run(5.minutes)
            val first = calls.of("a").count { it.feed == "all" }
            assertEquals(2, first)

            run(6.days)
            assertEquals(first, calls.of("a").count { it.feed == "all" && it.at < 6.days.inWholeMilliseconds })

            run(2.days)
            assertTrue(calls.of("a").count { it.feed == "all" } > first)
        }
}
