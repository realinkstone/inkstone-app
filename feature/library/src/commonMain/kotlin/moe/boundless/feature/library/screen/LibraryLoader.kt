package moe.boundless.feature.library.screen

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.toScreenError
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryOrdering
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.Tracer
import moe.boundless.core.tracing.traced
import moe.boundless.data.library.LibraryPages
import moe.boundless.feature.library.ContinueCard
import moe.boundless.feature.library.LibraryCard
import moe.boundless.feature.library.LibraryPhase
import moe.boundless.feature.library.LibrarySelection
import moe.boundless.feature.library.LibrarySourcePill

/** Titles a page asks for. */
internal const val PAGE_SIZE: Int = 60

/** How many times in a row a short page is asked again while the list already has a card. An empty list asks without a limit. */
internal const val MAX_REASKS: Int = 4

/** What a load does to the list. */
internal enum class LoadKind {
    /** The first page of a query, after the list was cleared. */
    First,

    /** The page after the cursor, appended to the cards held. */
    More,

    /** The loaded prefix read again from the start, replacing the cards, after a change. */
    Refresh,
}

/**
 * Reads the pages of the Library for the holder (design sections 4 and 6). One load runs at a time: a newer one drops the
 * answer of the one it replaces (a generation), so a stale page never reaches the list. A load is one `page` call and then the
 * ask again rule while the page is short, and its result is published once.
 *
 * Everything here runs on the holder's lane, and so does each load, which mapped rows into cards there and not on the main
 * thread. [onChanged] runs on the lane after each change the screen shows.
 */
internal class LibraryLoader(
    private val model: LibraryModel,
    private val pages: LibraryPages,
    private val scope: CoroutineScope,
    private val lane: CoroutineDispatcher,
    private val tracer: Tracer,
    private val onChanged: () -> Unit,
) {
    private var generation = 0
    private var job: Job? = null
    private var inFlight: LoadKind? = null

    /** Starts again from the first page of the query the model now holds: the list is cleared and a load is asked for. */
    fun restart() {
        abandon()
        // A chip the swipe already showed keeps its first titles on screen until the real page lands, so the list never blanks.
        val base = model.query().copy(progress = LibraryProgressFilter.All)
        model.cards = if (model.everLoaded && base == model.previewBase) model.previews[model.progress].orEmpty() else emptyList()
        if (!model.continueShown()) model.continueReading = emptyList()
        model.cursor = null
        model.exhausted = false
        model.error = null
        model.pagingError = null
        model.selection = LibrarySelection()
        model.loadedQuery = model.query()
        model.phase = if (model.everLoaded) LibraryPhase.Ready else LibraryPhase.Loading
        model.loadingMore = model.everLoaded
        start(LoadKind.First)
    }

    /**
     * Reads the loaded prefix again after a change, keeping its length, and replaces the cards once. A first page that is still
     * in flight is asked again instead, so that it sees the write the change made.
     */
    fun refresh() {
        if (inFlight == LoadKind.First) {
            abandon()
            start(LoadKind.First)
            return
        }
        abandon()
        model.loadingMore = false
        start(LoadKind.Refresh)
    }

    /** The grid is near its end. Ignored while a load runs and after the last page; a failed page is asked again. */
    fun loadMore() {
        if (inFlight != null || model.cursor == null || model.phase != LibraryPhase.Ready) return
        model.pagingError = null
        model.loadingMore = true
        start(LoadKind.More)
        onChanged()
    }

    /** Whether a load is running. */
    val isLoading: Boolean get() = inFlight != null

    private fun abandon() {
        job?.cancel()
        job = null
        generation += 1
        inFlight = null
    }

    private fun start(kind: LoadKind) {
        val mine = generation + 1
        generation = mine
        inFlight = kind
        val query = model.loadedQuery ?: model.query()
        val gate = model.gate
        val showContinue = model.continueShown()
        if (kind != LoadKind.More) {
            model.loadedGate = gate
            model.loadedContinue = showContinue
        }
        val span = if (kind == LoadKind.First && !model.everLoaded) null else TraceNames.SCREEN_LIBRARY_PAGE
        job =
            scope.launch(lane) {
                if (span == null) {
                    load(mine, kind, query, gate, showContinue)
                } else {
                    tracer.traced(span) { load(mine, kind, query, gate, showContinue) }
                }
            }
    }

    private suspend fun load(
        mine: Int,
        kind: LoadKind,
        query: LibraryQuery,
        gate: LibraryGate,
        showContinue: Boolean,
    ) {
        val appending = kind == LoadKind.More
        val cards = ArrayList<LibraryCard>(if (appending) model.cards.size + PAGE_SIZE else PAGE_SIZE)
        val seen = HashSet<String>()
        if (appending) {
            cards.addAll(model.cards)
            model.cards.mapTo(seen) { it.key }
        }
        val wanted = if (kind == LoadKind.Refresh) maxOf(model.unpinnedHeld(), PAGE_SIZE) else PAGE_SIZE
        var got = 0
        var after: LibraryCursor? = if (appending) model.cursor else null
        var reAsks = 0
        var next: LibraryCursor?
        while (true) {
            val outcome = pages.page(query, after, wanted - got, gate.visibility)
            if (mine != generation) return
            val page =
                when (outcome) {
                    is Outcome.Failure -> return failed(kind, outcome.error)
                    is Outcome.Success -> outcome.value
                }
            LibraryCards.appendTo(cards, seen, page.rows, gate, model.revealed)
            got += page.rows.count { !it.pinned }
            // A cursor that did not move can never reach another row, so it is the end of the list.
            next = page.next?.takeIf { it != after }
            if (next == null || got >= wanted) break
            // An empty list is never near its end, so it keeps asking: every ask moves the cursor on and the table ends.
            if (cards.isNotEmpty() && reAsks >= MAX_REASKS) break
            reAsks += 1
            after = next
            yield()
            if (mine != generation) return
        }
        val continueRows = if (kind == LoadKind.More) null else readContinue(gate, showContinue)
        val pills = if (kind == LoadKind.More) null else readPills()
        if (mine != generation) return
        model.cards = cards
        model.cursor = next
        model.exhausted = next == null
        model.error = null
        model.pagingError = null
        model.phase = LibraryPhase.Ready
        model.everLoaded = true
        model.loadingMore = false
        // A title that left the list (removed, hidden) cannot stay picked.
        if (model.selection.keys.any { it !in seen }) {
            model.selection = model.selection.copy(keys = model.selection.keys.filterTo(HashSet()) { it in seen })
        }
        if (continueRows != null) model.continueReading = continueRows
        if (pills != null) model.pills = pills
        inFlight = null
        onChanged()
    }

    private fun failed(
        kind: LoadKind,
        error: AppError,
    ) {
        val shown = error.toScreenError()
        when (kind) {
            LoadKind.First -> {
                model.error = shown
                model.phase = LibraryPhase.Failed
            }

            // A later page, or the prefix read again, failed: the cards stay and the footer offers to ask again.
            LoadKind.More, LoadKind.Refresh -> {
                model.pagingError = shown
            }
        }
        model.loadingMore = false
        inFlight = null
        onChanged()
    }

    /** The Continue row, or null to leave the one held (a failed read must not blank it). */
    private suspend fun readContinue(
        gate: LibraryGate,
        shown: Boolean,
    ): List<ContinueCard>? {
        if (!shown) return emptyList()
        return when (val outcome = pages.continueReading(LibraryOrdering.CONTINUE_LIMIT, gate.visibility)) {
            is Outcome.Success -> LibraryCards.continueCards(outcome.value, gate, model.revealed)
            is Outcome.Failure -> null
        }
    }

    /** One pill per source, the first of a repeated id winning (a lazy list throws on a repeated key). */
    private suspend fun readPills(): List<LibrarySourcePill>? =
        when (val outcome = pages.sourceOptions()) {
            is Outcome.Success -> {
                val seen = HashSet<String>()
                outcome.value.filter { seen.add(it.sourceId) }.map { LibrarySourcePill(it.sourceId, it.label, it.titleCount) }
            }

            is Outcome.Failure -> {
                null
            }
        }
}
