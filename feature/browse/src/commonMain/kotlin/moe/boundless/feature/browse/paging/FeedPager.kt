package moe.boundless.feature.browse.paging

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.toScreenError
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.Tracer
import moe.boundless.core.tracing.traced
import moe.boundless.feature.browse.EmptyReason
import moe.boundless.feature.browse.PagingState
import moe.boundless.feature.browse.TitleCard
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Asks the source for the page behind [cursor], the `metadata` of the page before it, or for the first page when it is null. */
internal typealias PageFetch = suspend (cursor: String?) -> Outcome<SourceSearchPage>

/** Pages of one feed, search or filter that are ever loaded. A source that never ends is cut here. */
internal const val MAX_PAGES_PER_FEED = 400

/** Empty pages in a row, while nothing is loaded, after which loading stops by itself. */
internal const val MAX_CONSECUTIVE_EMPTY_PAGES = 5

/** Pages in a row that added no title the reader may see, while none is shown, after which loading stops by itself. */
internal const val MAX_BARREN_PAGES = 3

/** How long a scroll cannot ask again after a page failed. */
internal val FAILURE_COOLDOWN = 4.seconds

/**
 * The paging of one feed (design section 6.1): one page in flight, the cursor handed back untouched, repeats dropped, the
 * cards of the titles the content rules show, and the rules that stop the loading.
 *
 * Everything here is confined to [lane], a lane of one: the caller only touches the pager from it, and so does every
 * page the pager starts. Whole steps run without being interleaved, so the pager needs no lock and a page that lands while
 * the content rules change is ordered with it. [onChanged] runs on [lane] after each change the screen shows.
 */
internal class FeedPager(
    private val scope: CoroutineScope,
    private val lane: CoroutineDispatcher,
    private val clock: Clock,
    private val tracer: Tracer,
    private val mapTitle: TitleCardMapper,
    private val onChanged: () -> Unit,
) {
    /** The cards of the titles loaded so far that the rules show. Replaced, never changed in place. */
    var items: List<TitleCard> = emptyList()
        private set

    /** Why the last page failed, until the next one starts. */
    var error: ScreenError? = null
        private set

    private var gate = TitleGate(ContentRules(), null)
    private var fetch: PageFetch? = null
    private var generation = 0
    private var job: Job? = null
    private val titles = ArrayList<LoadedTitle>()
    private val seenIds = HashSet<String>()
    private val revealed = HashSet<String>()
    private var nextMetadata: String? = null
    private var isLast = false
    private var pagesLoaded = 0
    private var consecutiveEmptyPages = 0
    private var barrenPages = 0
    private var lastFailureAt: Instant? = null
    private var inFlight = false

    /** What the paging is doing now. */
    val paging: PagingState
        get() =
            PagingState(
                isLoading = inFlight,
                isReplacing = inFlight && pagesLoaded == 0,
                endReached = isLast,
                autoFillStopped = autoFillStopped,
                pagesLoaded = pagesLoaded,
            )

    /** Why the grid is empty, or null while it has cards, is loading, failed or has not asked yet. */
    val emptyReason: EmptyReason?
        get() =
            when {
                fetch == null || inFlight || error != null || items.isNotEmpty() -> null
                titles.isNotEmpty() -> EmptyReason.AllHidden
                pagesLoaded > 0 -> EmptyReason.NoResults
                else -> null
            }

    private val autoFillStopped: Boolean
        get() =
            fetch != null && !inFlight && !isLast && error == null && items.isEmpty() && titles.isNotEmpty() &&
                barrenPages >= MAX_BARREN_PAGES

    /** Starts again from the first page with [fetch]: drops the page in flight and every title, and asks. */
    fun reset(
        gate: TitleGate,
        fetch: PageFetch,
    ) {
        abandon()
        this.gate = gate
        this.fetch = fetch
        clearLoaded()
        startPage()
        onChanged()
    }

    /** Stops asking and empties the grid, for a source the screen may not load. */
    fun stop() {
        abandon()
        fetch = null
        clearLoaded()
        onChanged()
    }

    /** The reader scrolled near the end. Ignored while a page runs, after the end and for a few seconds after a failure. */
    fun loadMore() {
        if (fetch == null || inFlight || isLast || inCooldown()) return
        startPage()
        onChanged()
    }

    /** The explicit "Load more" or Retry. Allowed in the cooldown, and a stop for too many barren pages is lifted. */
    fun continueLoading() {
        if (fetch == null || inFlight || isLast) return
        barrenPages = 0
        lastFailureAt = null
        startPage()
        onChanged()
    }

    /**
     * Applies [next] to the titles already loaded. The cards are made again only when the rules decide differently for some
     * kind of title. When that leaves nothing to show and the source has more, loading goes on with a clean count.
     */
    fun regate(next: TitleGate) {
        val changed = next.outcomes != gate.outcomes || next.keywords != gate.keywords
        gate = next
        if (!changed || fetch == null) return
        items = cardsOf(titles)
        if (items.isEmpty() && titles.isNotEmpty()) {
            barrenPages = 0
            maybeAutoLoad()
        }
        onChanged()
    }

    /** Shows the cover of a blurred card for as long as the screen lives. A card that is not blurred is left alone. */
    fun reveal(mangaId: String) {
        val index = items.indexOfFirst { it.mangaId == mangaId }
        if (index < 0 || !items[index].coverBlurred) return
        revealed += mangaId
        val next = ArrayList(items)
        next[index] = next[index].copy(coverBlurred = false)
        items = next
        onChanged()
    }

    private fun inCooldown(): Boolean = lastFailureAt?.let { clock.now() - it < FAILURE_COOLDOWN } == true

    /** Cancels the page in flight. An answer that still arrives belongs to an older generation and is dropped. */
    private fun abandon() {
        job?.cancel()
        job = null
        generation += 1
        inFlight = false
    }

    private fun clearLoaded() {
        titles.clear()
        seenIds.clear()
        items = emptyList()
        error = null
        nextMetadata = null
        isLast = false
        pagesLoaded = 0
        consecutiveEmptyPages = 0
        barrenPages = 0
        lastFailureAt = null
    }

    /** Asks for the next page. The caller publishes. */
    private fun startPage() {
        val fetch = fetch ?: return
        val started = generation
        val cursor = nextMetadata
        val span = if (pagesLoaded == 0) TraceNames.SCREEN_BROWSE_FIRST_PAGE else TraceNames.SCREEN_BROWSE_NEXT_PAGE
        inFlight = true
        error = null
        job =
            scope.launch(lane) {
                tracer.traced(span) {
                    val outcome = fetch(cursor)
                    if (started == generation) settle(outcome)
                }
            }
    }

    private fun settle(outcome: Outcome<SourceSearchPage>) {
        inFlight = false
        when (outcome) {
            is Outcome.Success -> {
                absorb(outcome.value)
                maybeAutoLoad()
            }

            is Outcome.Failure -> {
                error = outcome.error.toScreenError()
                lastFailureAt = clock.now()
            }
        }
        onChanged()
    }

    private fun absorb(page: SourceSearchPage) {
        val fresh = page.results.filter { seenIds.add(it.mangaId) }.map { it.toLoadedTitle() }
        titles += fresh
        val cards = cardsOf(fresh)
        if (cards.isNotEmpty()) {
            val next = ArrayList<TitleCard>(items.size + cards.size)
            next.addAll(items)
            next.addAll(cards)
            items = next
        }
        pagesLoaded += 1
        nextMetadata = page.metadata
        // A page of nothing new means the source ignores its cursor.
        isLast = page.metadata == null || (page.results.isNotEmpty() && fresh.isEmpty()) || pagesLoaded >= MAX_PAGES_PER_FEED
        lastFailureAt = null
        consecutiveEmptyPages = if (page.results.isEmpty()) consecutiveEmptyPages + 1 else 0
        barrenPages = if (cards.isEmpty()) barrenPages + 1 else 0
    }

    /**
     * Loads on without the reader when nothing is loaded yet and the pages come back empty, and when titles loaded but the
     * rules show none. Both stop at a cap, so a source or a rule set that never yields a card cannot page a catalog to its end.
     */
    private fun maybeAutoLoad() {
        if (inFlight || isLast || error != null) return
        if (titles.isEmpty()) {
            if (consecutiveEmptyPages < MAX_CONSECUTIVE_EMPTY_PAGES) startPage()
        } else if (items.isEmpty() && barrenPages < MAX_BARREN_PAGES) {
            startPage()
        }
    }

    private fun cardsOf(source: List<LoadedTitle>): List<TitleCard> {
        val cards = ArrayList<TitleCard>(source.size)
        for (title in source) {
            when (gate.actionFor(title.contentRating, title.tags)) {
                ContentAction.Hide -> Unit
                ContentAction.Blur -> cards += mapTitle(title, title.id !in revealed)
                ContentAction.Show -> cards += mapTitle(title, false)
            }
        }
        return cards
    }
}
