package moe.boundless.data.sources.catalog

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.model.catalog.CatalogProgress
import moe.boundless.data.sources.http.RateLaneStatuses
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** What the All Sources page asks of the background build. */
public interface CatalogCrawl {
    public val progress: StateFlow<CatalogProgress>

    /** All Sources opened: look at the first pages now. Pages fetched in the last 30 minutes are not fetched again. */
    public fun requestFirstPages()

    /** Pull to refresh: fetch the first pages of every source again now. */
    public fun refreshFirstPagesNow()

    /** The catalogue was emptied: forget where the crawl stood and read every source again from its first page. */
    public fun restart()
}

/** The crawl of a graph without a database: does nothing. */
internal object NoCatalogCrawl : CatalogCrawl {
    override val progress: StateFlow<CatalogProgress> = MutableStateFlow(CatalogProgress()).asStateFlow()

    override fun requestFirstPages() {}

    override fun refreshFirstPagesNow() {}

    override fun restart() {}
}

/** The numbers of the crawl, in one place so a test can shrink them. */
internal data class CrawlTuning(
    val workers: Int = 2,
    val batchPages: Int = 8,
    val pageGap: Duration = 1200.milliseconds,
    val pageTimeout: Duration = 45.seconds,
    val freshFor: Duration = 30.minutes,
    val repassAfter: Duration = 7.days,
    val maxPages: Int = 500,
    val backoff: List<Duration> = listOf(1.minutes, 5.minutes, 30.minutes, 2.hours, 12.hours),
    val idleWake: Duration = 1.hours,
    val titlesEvery: Duration = 2.seconds,
)

/**
 * Builds the whole merged catalogue in the background (docs/design/merged-catalogue.md, section 2). Only while the app is in front.
 *
 * Phase 1 takes the first page of every enabled, unlocked source's latest feed and lead feed, again when they are 30 minutes old.
 * Phase 2, when Build Whole Catalogue is on, pages each source's feeds to their end by the cursor each page gives, keeping where it
 * stands so a restart resumes. A source gets a turn of up to [CrawlTuning.batchPages] pages back to back, two sources at a time,
 * a pause between a source's pages, a paused lane skipped, and a failure retried later on a growing delay: a source is never dropped.
 *
 * All state is touched on [scope], which must run one coroutine at a time.
 */
public class CatalogCrawler internal constructor(
    private val store: CatalogStore,
    private val runtime: SourceRuntime,
    private val installed: Flow<List<InstalledSource>>,
    private val rules: Flow<ContentRules>,
    private val wholeCatalogue: Flow<Boolean>,
    private val inFront: Flow<Boolean>,
    private val lanes: RateLaneStatuses,
    private val clock: Clock,
    private val errorLog: ErrorLog,
    private val scope: CoroutineScope,
    private val tuning: CrawlTuning = CrawlTuning(),
) : CatalogCrawl {
    private val mutableProgress = MutableStateFlow(CatalogProgress())
    override val progress: StateFlow<CatalogProgress> = mutableProgress.asStateFlow()

    private data class Target(
        val id: String,
        val medium: SourceMedium,
        val pinnedFeedIds: List<String>,
    )

    private data class Plan(
        val targets: List<Target>,
        val installedIds: Set<String>,
        val deep: Boolean,
        val front: Boolean,
        // Counts the restarts, so a plan after one differs from the one before and the run begins again.
        val epoch: Int,
    )

    private enum class Kind { First, Deep }

    private class Turn(
        val target: Target,
        val kind: Kind,
    )

    private class Scan(
        val next: Turn?,
        val wakeAt: Long?,
        val done: Int,
        val pending: Int,
    )

    private val poke = Channel<Unit>(Channel.CONFLATED)
    private val epoch = MutableStateFlow(0)
    private var started = false
    private var forceBefore = 0L
    private var deepPages = 0
    private var titles = 0
    private var titlesAt = 0L

    // Per run of a plan.
    private var plan = Plan(emptyList(), emptySet(), deep = false, front = false, epoch = 0)
    private val rows = HashMap<String, MutableMap<String, CrawlRow>>()
    private val active = HashSet<String>()
    private val lastRequest = HashMap<String, Long>()
    private val lastTurn = HashMap<String, Long>()
    private val arrivals = LinkedHashSet<String>()
    private var knownTargets: Set<String>? = null

    /** Starts watching the sources, the setting and whether the app is in front. Calling it again does nothing. */
    public fun start() {
        if (started) return
        started = true
        scope.launch {
            combine(installed, rules, wholeCatalogue, inFront, epoch) { list, rule, whole, front, era ->
                planOf(list, rule, whole, front, era)
            }.distinctUntilChanged()
                .collectLatest { run(it) }
        }
    }

    override fun requestFirstPages() {
        poke.trySend(Unit)
    }

    override fun refreshFirstPagesNow() {
        forceBefore = now()
        poke.trySend(Unit)
    }

    override fun restart() {
        epoch.update { it + 1 }
    }

    private fun planOf(
        list: List<InstalledSource>,
        rule: ContentRules,
        whole: Boolean,
        front: Boolean,
        era: Int,
    ): Plan {
        val readable = list.distinctBy { it.id }.filter { it.enabled && it.browsable && !rule.isSourceLocked(it) }
        return Plan(
            targets = readable.map { Target(it.id, it.medium, it.pinnedFeedIds) },
            installedIds = list.mapTo(HashSet()) { it.id },
            deep = whole,
            front = front,
            epoch = era,
        )
    }

    private fun now(): Long = clock.now().toEpochMilliseconds()

    private suspend fun run(next: Plan) {
        val before = knownTargets
        plan = next
        active.clear()
        if (before != null) {
            // A source that came after the crawl began, or was switched on, goes to the front of the line.
            for (target in next.targets) if (target.id !in before) arrivals += target.id
        }
        knownTargets = next.targets.mapTo(HashSet()) { it.id }
        arrivals.retainAll(knownTargets.orEmpty())
        if (!next.front) {
            publish(building = false)
            return
        }
        // A removed source's titles, tags and crawl state go; an empty list may be a store not read yet, so it never empties it.
        if (next.installedIds.isNotEmpty()) store.keepOnly(next.installedIds)
        rows.clear()
        for (row in store.crawlRows()) rows.getOrPut(row.sourceId) { HashMap() }[row.feedId] = row
        refreshTitles(force = true)
        publish()
        coroutineScope {
            repeat(tuning.workers) { launch { worker() } }
        }
    }

    private suspend fun worker() {
        while (true) {
            val scan = survey()
            publish(scan)
            val turn = scan.next
            if (turn == null) {
                val wait = scan.wakeAt?.let { (it - now()).coerceAtLeast(1L).milliseconds } ?: tuning.idleWake
                withTimeoutOrNull(wait.coerceAtMost(tuning.idleWake)) { poke.receive() }
                continue
            }
            active += turn.target.id
            try {
                work(turn)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                errorLog.record("Catalogue: crawling ${turn.target.id} failed: ${failure.message}", LogLevel.Warning)
                fail(turn.target.id, CrawlRow.FIRST_PAGES)
            } finally {
                active -= turn.target.id
                lastTurn[turn.target.id] = now()
                if (turn.kind == Kind.Deep || !plan.deep) arrivals -= turn.target.id
                poke.trySend(Unit)
            }
        }
    }

    // What to do next: the stalest first pages, else the next source for deep pages, else when to look again.
    private fun survey(): Scan {
        val at = now()
        var wake = Long.MAX_VALUE

        fun wakeAt(time: Long) {
            if (time > at && time < wake) wake = time
        }
        val firsts = ArrayList<Pair<Target, Long>>()
        val deeps = ArrayList<Pair<Target, Long>>()
        var done = 0
        var pending = 0
        for (target in plan.targets) {
            val id = target.id
            val own = rows[id]
            val first = own?.get(CrawlRow.FIRST_PAGES)
            val last = first?.lastPageAt ?: 0L
            val stale = last == 0L || at - last >= tuning.freshFor.inWholeMilliseconds || last < forceBefore
            var needs = stale
            var deepReady = false
            if (!stale) {
                wakeAt(last + tuning.freshFor.inWholeMilliseconds)
                if (plan.deep && own != null) {
                    for ((feedId, row) in own) {
                        if (feedId == CrawlRow.FIRST_PAGES) continue
                        if (row.exhausted) {
                            val again = row.lastPageAt + tuning.repassAfter.inWholeMilliseconds
                            if (at >= again) deepReady = true else wakeAt(again)
                        } else if (row.retryAt <= at) {
                            deepReady = true
                        } else {
                            wakeAt(row.retryAt)
                        }
                    }
                    needs = deepReady
                }
            }
            if (id in active) {
                pending += 1
                continue
            }
            if (!needs) {
                done += 1
                continue
            }
            val gate = first?.retryAt ?: 0L
            if (gate > at) {
                // In backoff: counted as done for now, never dropped.
                wakeAt(gate)
                done += 1
                continue
            }
            pending += 1
            val paused = lanes.statusOf(id).pausedUntil?.toEpochMilliseconds()
            if (paused != null && paused > at) {
                wakeAt(paused)
                continue
            }
            if (stale) {
                firsts += target to last
            } else {
                deeps += target to (lastTurn[id] ?: 0L)
            }
        }
        val next =
            pick(firsts)?.let { Turn(it, Kind.First) }
                ?: pick(deeps)?.let { Turn(it, Kind.Deep) }
        return Scan(next, wake.takeIf { it != Long.MAX_VALUE }, done, pending)
    }

    // New sources first, then whoever waited longest; the list order breaks a tie.
    private fun pick(candidates: List<Pair<Target, Long>>): Target? =
        candidates
            .withIndex()
            .minWithOrNull(
                compareBy<IndexedValue<Pair<Target, Long>>> { if (it.value.first.id in arrivals) 0 else 1 }
                    .thenBy { it.value.second }
                    .thenBy { it.index },
            )?.value
            ?.first

    private suspend fun work(turn: Turn) {
        val target = turn.target
        val client =
            when (val outcome = runtime.clientFor(target.id)) {
                is Outcome.Success -> outcome.value
                is Outcome.Failure -> return fail(target.id, CrawlRow.FIRST_PAGES)
            }
        val order = CatalogFeeds.crawlOrder(client.feeds, target.pinnedFeedIds)
        syncRows(target, order)
        if (turn.kind == Kind.First) firstPages(target, client) else deepPages(target, client, order)
    }

    // One crawl row per feed (and per kind for a source that holds both), so a restart knows what is left without the engine.
    private suspend fun syncRows(
        target: Target,
        order: List<SourceFeed>,
    ) {
        val own = rows.getOrPut(target.id) { HashMap() }
        val keys = order.flatMap { feedKeys(target, it) }.toSet()
        for (key in keys) {
            if (key !in own) put(CrawlRow(target.id, key, passStartedAt = now()))
        }
        // A feed the source no longer declares is finished, not failing forever. A finished one is stamped again when its week is up, so
        // the survey never finds it due while no declared feed is, which would turn the same empty turn over and over.
        for ((key, row) in own.toList()) {
            if (key == CrawlRow.FIRST_PAGES || key in keys) continue
            val due = row.exhausted && now() - row.lastPageAt >= tuning.repassAfter.inWholeMilliseconds
            if (!row.exhausted || due) put(row.copy(exhausted = true, lastPageAt = now()))
        }
    }

    private fun feedKeys(
        target: Target,
        feed: SourceFeed,
    ): List<String> =
        if (target.medium == SourceMedium.Both) {
            listOf("${feed.id}$COMICS_SUFFIX", "${feed.id}$NOVEL_SUFFIX")
        } else {
            listOf(feed.id)
        }

    private suspend fun firstPages(
        target: Target,
        client: SourceClient,
    ) {
        val latest = CatalogFeeds.latest(client.feeds)
        val lead = CatalogFeeds.lead(client.feeds, target.pinnedFeedIds)
        val latestId = latest?.id ?: SourceSearchQuery.DEFAULT_FEED
        var answered = false
        val latestPage = fetch(target.id, client, SourceSearchQuery(feed = latestId))
        if (latestPage != null) {
            answered = true
            store.record(target.id, latestPage.results, target.medium, CatalogFeed.Latest, firstPage = true)
            share(target, latestId, latestPage)
        }
        if (lead != null && lead.id != latestId) {
            val leadPage = fetch(target.id, client, SourceSearchQuery(feed = lead.id))
            if (leadPage != null) {
                answered = true
                store.record(target.id, leadPage.results, target.medium, CatalogFeed.Popular, firstPage = true)
                share(target, lead.id, leadPage)
            }
        } else if (latestPage != null) {
            store.record(target.id, latestPage.results, target.medium, CatalogFeed.Popular, firstPage = true)
        }
        if (!answered) return fail(target.id, CrawlRow.FIRST_PAGES)
        val first = row(target.id, CrawlRow.FIRST_PAGES)
        put(first.copy(lastPageAt = now(), failures = 0, retryAt = 0))
        refreshTitles()
        publish()
    }

    // The first page a feed gave is the first page of its deep pass too, when that pass has not begun.
    private suspend fun share(
        target: Target,
        feedId: String,
        page: SourceSearchPage,
    ) {
        if (target.medium == SourceMedium.Both) return
        val row = rows[target.id]?.get(feedId) ?: return
        if (row.pages != 0 || row.exhausted || row.cursor != null) return
        put(
            row.copy(
                cursor = page.metadata,
                pages = 1,
                exhausted = page.metadata == null || page.results.isEmpty(),
                lastPageAt = now(),
            ),
        )
    }

    private suspend fun deepPages(
        target: Target,
        client: SourceClient,
        order: List<SourceFeed>,
    ) {
        val latestId = CatalogFeeds.latest(client.feeds)?.id ?: SourceSearchQuery.DEFAULT_FEED
        val leadId = CatalogFeeds.lead(client.feeds, target.pinnedFeedIds)?.id
        val streaks = HashMap<String, Int>()
        for (page in 0 until tuning.batchPages) {
            val paused = lanes.statusOf(target.id).pausedUntil?.toEpochMilliseconds()
            if (paused != null && paused > now()) return
            val (feed, key, medium) = nextFeed(target, order) ?: return
            val row = rows.getValue(target.id).getValue(key)
            val query =
                SourceSearchQuery(feed = feed.id, medium = medium.takeIf { target.medium == SourceMedium.Both }, metadata = row.cursor)
            val result = fetch(target.id, client, query)
            if (result == null) {
                fail(target.id, key)
                return
            }
            val kind =
                when (feed.id) {
                    latestId -> CatalogFeed.Latest
                    leadId -> CatalogFeed.Popular
                    else -> CatalogFeed.Other
                }
            // Ranks come from the first page; a source that holds both kinds takes them from its first pages only.
            val ranks = row.cursor == null && kind != CatalogFeed.Other && target.medium != SourceMedium.Both
            val fresh =
                store.record(
                    target.id,
                    result.results,
                    if (target.medium == SourceMedium.Both) medium else target.medium,
                    kind,
                    firstPage = ranks,
                    newSince = row.passStartedAt,
                )
            val streak = if (fresh == 0) (streaks[key] ?: 0) + 1 else 0
            streaks[key] = streak
            val pages = row.pages + 1
            val end =
                result.metadata == null ||
                    result.results.isEmpty() ||
                    result.metadata == row.cursor ||
                    streak >= STALE_PAGES ||
                    pages >= tuning.maxPages
            put(
                row.copy(
                    cursor = result.metadata ?: row.cursor,
                    pages = pages,
                    exhausted = end,
                    lastPageAt = now(),
                    failures = 0,
                    retryAt = 0,
                ),
            )
            deepPages += 1
            refreshTitles()
            publish()
        }
    }

    // The first feed, in crawl order, with a page to fetch now. A feed whose last pass ended a week ago begins again.
    private suspend fun nextFeed(
        target: Target,
        order: List<SourceFeed>,
    ): Triple<SourceFeed, String, SourceMedium>? {
        val own = rows[target.id] ?: return null
        val at = now()
        for (feed in order) {
            for (key in feedKeys(target, feed)) {
                var row = own[key] ?: continue
                if (row.exhausted && at - row.lastPageAt >= tuning.repassAfter.inWholeMilliseconds) {
                    row = row.copy(cursor = null, pages = 0, exhausted = false, passStartedAt = at)
                    put(row)
                }
                if (row.exhausted || row.retryAt > at) continue
                val medium =
                    when {
                        key.endsWith(COMICS_SUFFIX) -> SourceMedium.Comics
                        key.endsWith(NOVEL_SUFFIX) -> SourceMedium.Novel
                        else -> target.medium
                    }
                return Triple(feed, key, medium)
            }
        }
        return null
    }

    // One page of a feed: null when the source did not answer in time or answered with an error. Spaced from the last request.
    private suspend fun fetch(
        sourceId: String,
        client: SourceClient,
        query: SourceSearchQuery,
    ): SourceSearchPage? {
        val wait = (lastRequest[sourceId] ?: 0L) + tuning.pageGap.inWholeMilliseconds - now()
        if (wait > 0) delay(wait)
        val page = withTimeoutOrNull(tuning.pageTimeout) { client.search(query) }
        lastRequest[sourceId] = now()
        return (page as? Outcome.Success)?.value
    }

    private suspend fun fail(
        sourceId: String,
        feedId: String,
    ) {
        val row = rows[sourceId]?.get(feedId) ?: CrawlRow(sourceId, feedId, passStartedAt = now())
        val failures = row.failures + 1
        val wait = tuning.backoff[(failures - 1).coerceAtMost(tuning.backoff.lastIndex)]
        put(row.copy(failures = failures, retryAt = now() + wait.inWholeMilliseconds))
        publish()
    }

    private fun row(
        sourceId: String,
        feedId: String,
    ): CrawlRow = rows[sourceId]?.get(feedId) ?: CrawlRow(sourceId, feedId, passStartedAt = now())

    private suspend fun put(row: CrawlRow) {
        rows.getOrPut(row.sourceId) { HashMap() }[row.feedId] = row
        store.saveCrawl(row)
    }

    private suspend fun refreshTitles(force: Boolean = false) {
        val at = now()
        if (!force && at - titlesAt < tuning.titlesEvery.inWholeMilliseconds) return
        titlesAt = at
        titles = store.size()
    }

    private fun publish(scan: Scan? = null) {
        val found = scan ?: survey()
        publish(building = found.pending > 0, done = found.done)
    }

    private fun publish(
        building: Boolean,
        done: Int = mutableProgress.value.sourcesDone,
    ) {
        mutableProgress.value =
            CatalogProgress(
                titles = titles,
                sourcesDone = if (plan.front) done.coerceAtMost(plan.targets.size) else mutableProgress.value.sourcesDone,
                sourcesTotal = plan.targets.size,
                building = building,
                deepPages = deepPages,
            )
    }

    private companion object {
        const val STALE_PAGES = 2
        const val COMICS_SUFFIX = "|comics"
        const val NOVEL_SUFFIX = "|novel"
    }
}
