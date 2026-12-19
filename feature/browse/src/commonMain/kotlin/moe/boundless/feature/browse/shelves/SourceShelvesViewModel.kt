package moe.boundless.feature.browse.shelves

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.toScreenError
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.model.ratingFloor
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.sources.catalog.CatalogStore
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.browse.TitleCard
import moe.boundless.feature.browse.paging.LoadedTitle
import moe.boundless.feature.browse.paging.TitleGate
import moe.boundless.feature.browse.paging.titleCardMapper
import moe.boundless.feature.browse.paging.toBrowseItem
import moe.boundless.feature.browse.paging.toLoadedTitle

/**
 * State holder of the Search tab before anything is typed (the Flutter `SourceShelvesV4`): one shelf for every enabled source, in
 * the reader's order, each showing the titles of the source's lead feed. A shelf is asked for when it comes into view and not
 * before, at most [MAX_PARALLEL] at a time, and each has its own loading, empty and failed state so a source that is down costs
 * only its own shelf. The titles go through the same content rules as Browse: hidden ones are left out and blurred ones stay blurred
 * until the reader taps them. Everything below belongs to [lane].
 */
public class SourceShelvesViewModel internal constructor(
    private val runtime: SourceRuntime,
    installed: InstalledSourceRepository,
    content: ContentAccess,
    dispatchers: DispatcherProvider,
    private val catalog: CatalogStore? = null,
) : ScreenViewModel<SourceShelvesUiState, SourceShelvesEvent>() {
    private val mutableState = MutableStateFlow(SourceShelvesUiState())
    override val state: StateFlow<SourceShelvesUiState> = mutableState.asStateFlow()

    private val lane = dispatchers.default.limitedParallelism(1)
    private val permits = Semaphore(MAX_PARALLEL)

    private var sources: List<InstalledSource> = emptyList()
    private var rules = ContentRules()
    private var rulesRead = false
    private val requested = LinkedHashSet<String>()
    private val phases = HashMap<String, ShelfPhase>()
    private val feedNames = HashMap<String, String?>()
    private val loaded = HashMap<String, List<LoadedTitle>>()
    private val revealed = HashSet<String>()
    private val jobs = HashMap<String, Job>()
    private var generation = 0

    init {
        viewModelScope.launch(lane) {
            combine(installed.installed, content.rules) { list, next -> list to next }.collect { (list, next) ->
                sources = list.distinctBy { it.id }.filter { it.enabled && it.browsable }
                rules = next
                rulesRead = true
                val live = sources.mapTo(HashSet()) { it.id }
                for (gone in phases.keys.filter { it !in live }) forget(gone)
                regateAll()
                publish()
                // A shelf that was asked for before the sources or the rules were read can go now.
                for (id in requested.toList()) if (phases[id] == null || phases[id] == ShelfPhase.Waiting) ask(id)
            }
        }
    }

    override fun onEvent(event: SourceShelvesEvent) {
        viewModelScope.launch(lane) {
            when (event) {
                is SourceShelvesEvent.Show -> show(event.sourceId)
                is SourceShelvesEvent.Retry -> retry(event.sourceId)
                is SourceShelvesEvent.Reveal -> reveal(event.sourceId, event.mangaId)
                SourceShelvesEvent.Refresh -> refresh()
            }
        }
    }

    private fun show(sourceId: String) {
        if (!requested.add(sourceId) && phases[sourceId] != null && phases[sourceId] != ShelfPhase.Waiting) return
        ask(sourceId)
    }

    private fun retry(sourceId: String) {
        if (phases[sourceId] !is ShelfPhase.Failed) return
        ask(sourceId)
    }

    private fun refresh() {
        generation += 1
        for (job in jobs.values) job.cancel()
        jobs.clear()
        loaded.clear()
        phases.clear()
        feedNames.clear()
        for (id in requested.toList()) ask(id)
        publish()
    }

    private fun reveal(
        sourceId: String,
        mangaId: String,
    ) {
        if (!revealed.add("$sourceId:$mangaId")) return
        regate(sourceId)
        publish()
    }

    // Asks for the shelf unless it is closed, unknown or already on its way.
    private fun ask(sourceId: String) {
        if (!rulesRead) return
        val source = sources.firstOrNull { it.id == sourceId } ?: return
        if (rules.isSourceLocked(source)) {
            phases[sourceId] = ShelfPhase.Locked
            publish()
            return
        }
        if (jobs[sourceId]?.isActive == true) return
        phases[sourceId] = ShelfPhase.Loading
        publish()
        val started = generation
        jobs[sourceId] =
            viewModelScope.launch(lane) {
                val outcome = permits.withPermit { fetch(source) }
                if (started != generation) return@launch
                when (outcome) {
                    is Outcome.Success -> {
                        catalog?.let { store -> viewModelScope.launch { store.record(source.id, outcome.value.results, source.medium) } }
                        loaded[sourceId] =
                            outcome.value.results
                                .distinctBy { it.mangaId }
                                .map { it.toLoadedTitle() }
                        regate(sourceId)
                    }

                    is Outcome.Failure -> {
                        phases[sourceId] = ShelfPhase.Failed(outcome.error.toScreenError())
                    }
                }
                publish()
            }
    }

    // The lead feed of the source: its client, then the feeds it declares, then the first page of the one that leads.
    private suspend fun fetch(source: InstalledSource) =
        when (val client = runtime.clientFor(source.id)) {
            is Outcome.Failure -> {
                client
            }

            is Outcome.Success -> {
                val lead = LeadFeed.pick(client.value.feeds, source.pinnedFeedIds)
                feedNames[source.id] = lead?.name
                val medium = if (source.medium == SourceMedium.Both) SourceMedium.Comics else null
                client.value.search(SourceSearchQuery(feed = lead?.id ?: SourceSearchQuery.DEFAULT_FEED, medium = medium))
            }
        }

    private fun regateAll() {
        for (id in loaded.keys.toList()) regate(id)
        for (source in sources) if (rules.isSourceLocked(source) && phases[source.id] != null) phases[source.id] = ShelfPhase.Locked
    }

    // The loaded titles of a shelf again, under the rules as they stand.
    private fun regate(sourceId: String) {
        val titles = loaded[sourceId] ?: return
        val source = sources.firstOrNull { it.id == sourceId } ?: return
        val gate = TitleGate(rules, source.ratingFloor())
        val mapTitle = titleCardMapper(sourceId)
        val cards = ArrayList<TitleCard>(minOf(titles.size, MAX_ITEMS))
        for (title in titles) {
            if (cards.size == MAX_ITEMS) break
            when (gate.actionFor(title.contentRating, title.tags)) {
                ContentAction.Hide -> Unit
                ContentAction.Blur -> cards += mapTitle(title, "$sourceId:${title.id}" !in revealed)
                ContentAction.Show -> cards += mapTitle(title, false)
            }
        }
        phases[sourceId] = if (cards.isEmpty()) ShelfPhase.Empty else ShelfPhase.Ready(cards)
    }

    private fun forget(sourceId: String) {
        jobs.remove(sourceId)?.cancel()
        loaded.remove(sourceId)
        phases.remove(sourceId)
        feedNames.remove(sourceId)
        requested.remove(sourceId)
    }

    private fun publish() {
        mutableState.value =
            SourceShelvesUiState(
                shelves =
                    sources.map { source ->
                        SourceShelf(
                            source = source.toBrowseItem(locked = rules.isSourceLocked(source)),
                            feedName = feedNames[source.id],
                            phase = phases[source.id] ?: ShelfPhase.Waiting,
                        )
                    },
                isLoaded = rulesRead,
            )
    }

    private companion object {
        const val MAX_PARALLEL = 3
        const val MAX_ITEMS = 9
    }
}
