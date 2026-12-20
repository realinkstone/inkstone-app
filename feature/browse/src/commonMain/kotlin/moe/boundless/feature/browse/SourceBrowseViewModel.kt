package moe.boundless.feature.browse

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SortOption
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.core.model.library.CoverMarks
import moe.boundless.core.model.ratingFloor
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.content.CoverMarkFeed
import moe.boundless.data.sources.catalog.CatalogStore
import moe.boundless.data.sources.http.ResponseCacheInvalidator
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.browse.paging.BrowseRequest
import moe.boundless.feature.browse.paging.FeedPager
import moe.boundless.feature.browse.paging.FeedSections
import moe.boundless.feature.browse.paging.FeedSelection
import moe.boundless.feature.browse.paging.TagFilter
import moe.boundless.feature.browse.paging.TitleGate
import moe.boundless.feature.browse.paging.availabilityOf
import moe.boundless.feature.browse.paging.facts
import moe.boundless.feature.browse.paging.titleCardMapper
import moe.boundless.feature.browse.paging.toBrowseItem
import kotlin.time.Clock

/**
 * State holder of one source's browse screen: its feeds, the paged grid, search and tag filter, with the content rules
 * applied to every title (design sections 5.5 and 6.1).
 *
 * Every change to the screen runs on one lane of the default dispatcher, one step at a time: the events of the reader, the
 * installed list, the content rules and the pages that come back. So a page that lands while a rule changes is ordered with
 * it, and nothing here needs a lock. A step never waits for a source: a page is its own coroutine, and a newer request drops
 * its answer. The state is built on the lane and set on the main dispatcher.
 */
public class SourceBrowseViewModel internal constructor(
    private val sourceId: String,
    private val runtime: SourceRuntime,
    private val installed: InstalledSourceRepository,
    content: ContentAccess,
    appearance: AppearancePreferences,
    markFeed: CoverMarkFeed,
    private val responseCache: ResponseCacheInvalidator,
    clock: Clock,
    tracer: Tracer,
    dispatchers: DispatcherProvider,
    private val catalog: CatalogStore? = null,
) : ScreenViewModel<SourceBrowseUiState, SourceBrowseEvent>() {
    private val mutableState = MutableStateFlow(SourceBrowseUiState())
    override val state: StateFlow<SourceBrowseUiState> = mutableState.asStateFlow()

    private val lane = dispatchers.default.limitedParallelism(1)
    private val ids = IdSequence()
    private val pager = FeedPager(viewModelScope, lane, clock, tracer, titleCardMapper(sourceId), ::publish)
    private val sections = FeedSections(viewModelScope, lane, titleCardMapper(sourceId), ::publish)

    // Everything below belongs to the lane.
    private var source: InstalledSource? = null
    private var sourceRead = false
    private var rules: ContentRules? = null
    private var availability = BrowseAvailability.Loading
    private var sourceItem: BrowseSourceItem? = null
    private var gate = TitleGate(ContentRules(), null)
    private val feeds = FeedSelection()
    private var feedsCaptured = false
    private var showMediumToggle = false
    private var selectedMedium = SourceMedium.Comics
    private var layout = BrowseLayout.Default
    private var marks = CoverMarks()
    private var seeAll = false
    private var query = ""
    private val tags = TagFilter()
    private var tagsJob: Job? = null
    private var epoch = 0
    private var request = BrowseRequest(SourceSearchQuery.DEFAULT_FEED, null, emptyList(), null)
    private var sorts: List<SortOption> = emptyList()
    private var sortId: String? = null

    /** The feed id and name of the person whose titles are listed, from a title page's cast. */
    private var person: Pair<String, String>? = null
    private var navRequest: NavRequest<SourceBrowseDestination>? = null

    init {
        viewModelScope.launch(lane) {
            installed.installed
                .map { list -> list.firstOrNull { it.id == sourceId } }
                .distinctUntilChangedBy { it?.facts() }
                .collect { found ->
                    source = found
                    sourceRead = true
                    reconcile()
                }
        }
        viewModelScope.launch(lane) {
            content.rules.distinctUntilChanged().collect { next ->
                rules = next
                reconcile()
            }
        }
        viewModelScope.launch(lane) {
            markFeed.marks(installed.installed).distinctUntilChanged().collect { next ->
                marks = next
                publish()
            }
        }
        viewModelScope.launch(lane) {
            appearance.settings.map { it.browseLayout }.distinctUntilChanged().collect { next ->
                layout = next
                seeAll = false
                showSections()
                publish()
            }
        }
    }

    override fun onEvent(event: SourceBrowseEvent) {
        viewModelScope.launch(lane) { handle(event) }
    }

    private fun handle(event: SourceBrowseEvent) {
        when (event) {
            is SourceBrowseEvent.OpenSeeAll -> openSeeAll(event.feedId)
            SourceBrowseEvent.CloseSeeAll -> closeSeeAll()
            is SourceBrowseEvent.RetrySection -> sections.retry(event.feedId)
            is SourceBrowseEvent.SelectFeed -> selectFeed(event.feedId)
            is SourceBrowseEvent.TogglePinFeed -> togglePinFeed(event.feedId)
            is SourceBrowseEvent.SelectMedium -> selectMedium(event.medium)
            is SourceBrowseEvent.Search -> search(event.text.trim())
            SourceBrowseEvent.LoadTags -> loadTags()
            is SourceBrowseEvent.SelectSort -> selectSort(event.sortId)
            is SourceBrowseEvent.OpenPersonFeed -> openPerson(event.feed, event.name)
            SourceBrowseEvent.ClosePersonFeed -> closePerson()
            is SourceBrowseEvent.ToggleTag -> toggleTag(event.tagId)
            is SourceBrowseEvent.CycleTag -> cycleTag(event.tagId)
            is SourceBrowseEvent.ExcludeTag -> excludeTag(event.tagId)
            SourceBrowseEvent.ClearTags -> clearTags()
            SourceBrowseEvent.LoadMore -> pager.loadMore()
            SourceBrowseEvent.ContinueLoading -> pager.continueLoading()
            SourceBrowseEvent.Refresh -> refresh()
            is SourceBrowseEvent.RevealCover -> reveal(event.mangaId)
            is SourceBrowseEvent.OpenTitle -> openTitle(event.mangaId)
            is SourceBrowseEvent.NavHandled -> clearNavRequest(event.id)
        }
    }

    // The source and the rules

    /** Follows the installed list and the rules. Only a change of availability, pins or the gate does more than publish. */
    private fun reconcile() {
        val rules = rules ?: return
        if (!sourceRead) return
        val found = source
        val next = availabilityOf(found, rules)
        sourceItem = found?.toBrowseItem(locked = rules.isSourceLocked(found))
        val before = availability
        availability = next
        val browsable = if (next == BrowseAvailability.Ready) found else null
        when {
            next != before && browsable != null -> begin(browsable, rules)
            next != before -> leave()
            browsable != null -> follow(browsable, rules)
        }
        publish()
    }

    /** The source can be browsed now: start at the first page. */
    private fun begin(
        found: InstalledSource,
        rules: ContentRules,
    ) {
        epoch += 1
        feedsCaptured = false
        feeds.pin(found.pinnedFeedIds)
        showMediumToggle = found.medium == SourceMedium.Both
        gate = TitleGate(rules, found.ratingFloor(), tags.excludedLabels())
        seeAll = false
        sections.stop()
        pager.reset(gate, ::fetchPage)
    }

    /** The source cannot be browsed (any more): no request, no grid. */
    private fun leave() {
        epoch += 1
        feedsCaptured = false
        tagsJob?.cancel()
        tags.cancelled()
        sections.stop()
        pager.stop()
    }

    /** The source stays browsable: take what changed without touching the page, the feed or the scroll position. */
    private fun follow(
        found: InstalledSource,
        rules: ContentRules,
    ) {
        feeds.pin(found.pinnedFeedIds)
        showMediumToggle = found.medium == SourceMedium.Both
        gate = TitleGate(rules, found.ratingFloor(), tags.excludedLabels())
        pager.regate(gate)
        sections.regate(gate)
    }

    // Feeds, medium, search and tags

    private fun ready(): Boolean = availability == BrowseAvailability.Ready

    private fun selectFeed(feedId: String) {
        if (!ready() || feedId == feeds.selectedId || !feeds.declares(feedId)) return
        change { feeds.select(feedId) }
    }

    private fun togglePinFeed(feedId: String) {
        if (!ready() || !feeds.declares(feedId)) return
        viewModelScope.launch { installed.toggleFeedPinned(sourceId, feedId) }
    }

    private fun selectMedium(medium: SourceMedium) {
        val choosable = medium == SourceMedium.Comics || medium == SourceMedium.Novel
        if (!ready() || !showMediumToggle || !choosable || medium == selectedMedium) return
        change { selectedMedium = medium }
        if (layout == BrowseLayout.Sectioned && feedsCaptured) showSections()
    }

    private fun openSeeAll(feedId: String) {
        if (!ready() || layout != BrowseLayout.Sectioned || !feeds.declares(feedId)) return
        seeAll = true
        change { feeds.select(feedId) }
    }

    private fun closeSeeAll() {
        if (!seeAll) return
        seeAll = false
        publish()
    }

    private fun reveal(mangaId: String) {
        pager.reveal(mangaId)
        sections.reveal(mangaId)
    }

    // The rows of the List layout: started once the feeds are known, asked again for a refresh or another medium, and dropped in Top Bar.
    private fun showSections() {
        if (layout != BrowseLayout.Sectioned || !ready() || !feedsCaptured) {
            if (layout != BrowseLayout.Sectioned) sections.stop()
            return
        }
        sections.reset(feeds.chips, gate, if (showMediumToggle) selectedMedium else null, ::fetchSection)
    }

    private suspend fun fetchSection(request: BrowseRequest): Outcome<SourceSearchPage> =
        when (val loaded = runtime.clientFor(sourceId)) {
            is Outcome.Failure -> loaded
            is Outcome.Success -> loaded.value.search(request.toQuery(null)).also(::keep)
        }

    private fun search(text: String) {
        if (!ready() || text == query) return
        change { query = text }
    }

    private fun toggleTag(tagId: String) {
        if (!ready()) return
        change { tags.toggle(tagId) }
    }

    private fun cycleTag(tagId: String) {
        if (!ready()) return
        change { tags.cycle(tagId) }
    }

    private fun excludeTag(tagId: String) {
        if (!ready()) return
        change { tags.exclude(tagId) }
    }

    private fun clearTags() {
        if (!ready() || !tags.state.isActive) return
        change { tags.clear() }
    }

    private fun selectSort(id: String?) {
        if (!ready()) return
        // Only an order the source offered is sent; anything else goes back to the source's own.
        change { sortId = id?.takeIf { wanted -> sorts.any { it.id == wanted } } }
    }

    // A person's feed is the source's own id for them; it need not be one of the declared feeds. It starts clear of any search or tag.
    private fun openPerson(
        feed: String,
        name: String,
    ) {
        if (!ready() || feed.isBlank()) return
        change {
            person = feed to name.ifBlank { feed }
            query = ""
            tags.clear()
        }
    }

    private fun closePerson() {
        if (!ready() || person == null) return
        change { person = null }
    }

    /** Applies [mutate], and starts again from the first page when it changed what the source is asked. */
    private inline fun change(mutate: () -> Unit) {
        val before = requestNow()
        mutate()
        gate = gate.leaving(tags.excludedLabels())
        if (requestNow() != before) pager.reset(gate, ::fetchPage) else publish()
    }

    /**
     * A search or a chosen tag asks the default feed: a source documents `feed` as browse only and may ignore a tag on any
     * other. The selected feed is kept and asked again once both are cleared.
     */
    private fun requestNow(): BrowseRequest {
        val narrowed = query.isNotEmpty() || tags.state.isActive || sortId != null
        val personFeed = person?.first?.takeIf { query.isEmpty() && !tags.state.isActive }
        return BrowseRequest(
            feed =
                when {
                    personFeed != null -> personFeed
                    narrowed -> SourceSearchQuery.DEFAULT_FEED
                    else -> feeds.selectedId ?: SourceSearchQuery.DEFAULT_FEED
                },
            title = query.ifEmpty { null },
            tagIds = tags.selectedIds,
            excludedTagIds = tags.excludedIds,
            medium = if (showMediumToggle) selectedMedium else null,
            sortId = sortId,
        )
    }

    private fun loadTags() {
        if (!ready() || !tags.canAsk) return
        tags.asking()
        publish()
        val asked = epoch
        tagsJob =
            viewModelScope.launch(lane) {
                val outcome =
                    when (val loaded = runtime.clientFor(sourceId)) {
                        is Outcome.Failure -> loaded
                        is Outcome.Success -> loaded.value.searchTags()
                    }
                if (asked != epoch) return@launch
                tags.answered(outcome)
                // The orders come with the genres, from the same panel. A source that offers none, or fails to say, has no sort row.
                sorts = ((runtime.clientFor(sourceId) as? Outcome.Success)?.value?.sortOptions() as? Outcome.Success)?.value.orEmpty()
                if (asked != epoch) return@launch
                publish()
            }
    }

    // Pages

    /** One page: the source's client, then the feeds it declares the first time, then the page for [cursor]. */
    private suspend fun fetchPage(cursor: String?): Outcome<SourceSearchPage> =
        when (val loaded = runtime.clientFor(sourceId)) {
            is Outcome.Failure -> {
                loaded
            }

            is Outcome.Success -> {
                currentCoroutineContext().ensureActive()
                captureFeeds(loaded.value)
                if (cursor == null) request = requestNow()
                loaded.value.search(request.toQuery(cursor)).also(::keep)
            }
        }

    // Every page shown also feeds the merged catalogue, off the screen's path.
    private fun keep(page: Outcome<SourceSearchPage>) {
        val store = catalog ?: return
        val titles = (page as? Outcome.Success)?.value?.results ?: return
        val medium = source?.medium ?: return
        viewModelScope.launch { store.record(sourceId, titles, medium) }
    }

    /** Reads the feeds the source declares, once per run of the screen: pinned first, and the first chip chosen. */
    private fun captureFeeds(client: SourceClient) {
        if (feedsCaptured) return
        feedsCaptured = true
        feeds.declare(client.feeds)
        showSections()
        publish()
    }

    private fun refresh() {
        if (!ready()) return
        responseCache.invalidateAll()
        pager.reset(gate, ::fetchPage)
        showSections()
    }

    private fun openTitle(mangaId: String) {
        val card = pager.items.firstOrNull { it.mangaId == mangaId } ?: sections.card(mangaId) ?: return
        if (card.coverBlurred) return
        navRequest = NavRequest(ids.next(), SourceBrowseDestination.OpenSeries(SeriesRef(sourceId, mangaId)))
        publish()
    }

    private fun clearNavRequest(id: Long) {
        if (navRequest?.id != id) return
        navRequest = null
        publish()
    }

    /** Builds the state on the lane and sets it on the main dispatcher, in order, as the other holders do (design section 4). */
    private fun publish() {
        val next =
            SourceBrowseUiState(
                availability = availability,
                source = sourceItem,
                feeds = feeds.chips,
                selectedFeedId = feeds.selectedId,
                layout = layout,
                sections = if (layout == BrowseLayout.Sectioned) sections.sections else emptyList(),
                seeAll = seeAll,
                showMediumToggle = showMediumToggle,
                medium = selectedMedium,
                query = query,
                tags = tags.state,
                items = pager.items,
                paging = pager.paging,
                emptyReason = pager.emptyReason,
                error = pager.error,
                navRequest = navRequest,
                marks = marks,
                sortOptions = sorts,
                sortId = sortId,
                personName = person?.second,
            )
        viewModelScope.launch { mutableState.value = next }
    }
}
