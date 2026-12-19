package moe.boundless.feature.series.sources

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.model.library.LinkedSource
import moe.boundless.core.model.library.SourceBinding
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.LinkedSources
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository

/**
 * State holder of the Sources sheet of a series page (the Flutter Sources sheet and Link Another Source sheet). The page's title is
 * either a saved one or a copy linked to a saved one; either way the sheet lists the saved title's own source and its linked
 * copies, opens a copy's page, unlinks it, and binds another source's copy found by a search.
 */
public class SeriesSourcesViewModel internal constructor(
    private val series: SeriesRef,
    private val linkedSources: LinkedSources,
    private val installed: InstalledSourceRepository,
    private val runtime: SourceRuntime,
    private val content: ContentAccess,
) : ScreenViewModel<SourcesUiState, SourcesEvent>() {
    private val mutableState = MutableStateFlow(SourcesUiState())
    override val state: StateFlow<SourcesUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()
    private var binding: SourceBinding? = null
    private var sources: List<InstalledSource> = emptyList()
    private var search: Job? = null

    init {
        viewModelScope.launch {
            combine(linkedSources.observeBinding(series), installed.installed) { found, list -> found to list }.collect { (found, list) ->
                binding = found
                sources = list
                rebuild()
            }
        }
    }

    override fun onEvent(event: SourcesEvent) {
        when (event) {
            is SourcesEvent.OpenSource -> {
                open(event.series)
            }

            is SourcesEvent.AskUnlink -> {
                askUnlink(event.series)
            }

            SourcesEvent.ConfirmUnlink -> {
                confirmUnlink()
            }

            SourcesEvent.CancelUnlink -> {
                update { copy(unlinking = null) }
            }

            is SourcesEvent.StartLink -> {
                startLink(event.title)
            }

            SourcesEvent.CancelLink -> {
                search?.cancel()
                update { copy(link = null) }
            }

            is SourcesEvent.SelectCandidate -> {
                updateLink { copy(selected = event.sourceId, results = emptyList(), searched = false, error = null) }
            }

            is SourcesEvent.SetQuery -> {
                updateLink { copy(query = event.text) }
            }

            SourcesEvent.Search -> {
                runSearch()
            }

            is SourcesEvent.LinkResultTapped -> {
                linkResult(event.series)
            }

            is SourcesEvent.MessageShown -> {
                update { if (message?.id == event.id) copy(message = null) else this }
            }

            is SourcesEvent.NavHandled -> {
                update { if (navRequest?.id == event.id) copy(navRequest = null) else this }
            }
        }
    }

    private fun rebuild() {
        val found = binding
        val installedIds = sources.filter { it.enabled }.mapTo(HashSet()) { it.id }
        val pills =
            if (found == null) {
                emptyList()
            } else {
                buildList {
                    add(
                        SourcePill(
                            found.owner,
                            found.ownerLabel,
                            series == found.owner,
                            isOwner = true,
                            isAvailable =
                                found.owner.sourceId in installedIds,
                        ),
                    )
                    for (link in found.linked) {
                        add(
                            SourcePill(
                                link.series,
                                link.sourceLabel,
                                series == link.series,
                                isOwner = false,
                                isAvailable =
                                    link.series.sourceId in installedIds,
                            ),
                        )
                    }
                }
            }
        update {
            copy(
                isLoaded = true,
                owner = found?.owner,
                pills = pills,
                // A pill that vanished (unlinked from elsewhere) cannot be confirmed any more.
                unlinking = unlinking?.takeIf { asked -> pills.any { it.series == asked.series } },
            )
        }
    }

    private fun open(target: SeriesRef) {
        val pill = mutableState.value.pills.firstOrNull { it.series == target } ?: return
        if (pill.isCurrent) return
        if (!pill.isAvailable) {
            update { copy(message = UserMessage(ids.next(), "${pill.label} is no longer installed.", isError = true)) }
            return
        }
        update { copy(navRequest = NavRequest(ids.next(), SeriesSourcesDestination.OpenSeries(target))) }
    }

    private fun askUnlink(target: SeriesRef) {
        val pill = mutableState.value.pills.firstOrNull { it.series == target && !it.isOwner } ?: return
        update { copy(unlinking = pill) }
    }

    private fun confirmUnlink() {
        val pill = mutableState.value.unlinking ?: return
        val owner = binding?.owner ?: return
        update { copy(unlinking = null) }
        viewModelScope.launch {
            val removed = withContext(NonCancellable) { linkedSources.remove(owner, pill.series) }
            if (removed is Outcome.Failure) update { copy(message = UserMessage(ids.next(), removed.error.message, isError = true)) }
        }
    }

    private fun startLink(title: String) {
        val found = binding ?: return
        viewModelScope.launch {
            val rules = content.rules.first()
            val taken =
                HashSet<String>().apply {
                    add(found.owner.sourceId)
                    found.linked.mapTo(this) { it.series.sourceId }
                }
            val candidates =
                sources
                    .filter { it.enabled && it.browsable && it.id !in taken && !rules.isSourceLocked(it) }
                    .sortedBy { it.name.lowercase() }
                    .map { LinkCandidate(it.id, it.name) }
            val query = title.ifBlank { found.ownerLabel }
            update { copy(link = LinkSearch(candidates = candidates, selected = candidates.singleOrNull()?.sourceId, query = query)) }
        }
    }

    private fun runSearch() {
        val link = mutableState.value.link ?: return
        val sourceId = link.selected ?: return
        val text = link.query.trim()
        if (text.isEmpty() || link.isSearching) return
        updateLink { copy(isSearching = true, error = null, results = emptyList(), searched = false) }
        search?.cancel()
        search =
            viewModelScope.launch {
                val outcome =
                    when (val client = runtime.clientFor(sourceId)) {
                        is Outcome.Failure -> client
                        is Outcome.Success -> client.value.search(SourceSearchQuery(title = text))
                    }
                when (outcome) {
                    is Outcome.Failure -> {
                        updateLink { copy(isSearching = false, searched = true, error = outcome.error.message) }
                    }

                    is Outcome.Success -> {
                        val results =
                            outcome.value.results.map { manga ->
                                LinkResult(
                                    series = SeriesRef(sourceId, manga.mangaId),
                                    title = manga.title,
                                    cover =
                                        manga.image?.takeIf { it.isNotBlank() }?.let {
                                            ImageRef(
                                                url = it,
                                                sourceId = sourceId,
                                                headers = manga.headers,
                                            )
                                        },
                                )
                            }
                        updateLink { copy(isSearching = false, searched = true, results = results) }
                    }
                }
            }
    }

    private fun linkResult(target: SeriesRef) {
        val link = mutableState.value.link ?: return
        val owner = binding?.owner ?: return
        val name =
            link.candidates.firstOrNull { it.sourceId == target.sourceId }?.name ?: sources.firstOrNull { it.id == target.sourceId }?.name
                ?: return
        viewModelScope.launch {
            val added = withContext(NonCancellable) { linkedSources.add(owner, LinkedSource(target, name)) }
            when (added) {
                is Outcome.Failure -> update { copy(message = UserMessage(ids.next(), added.error.message, isError = true)) }
                is Outcome.Success -> update { copy(link = null) }
            }
        }
    }

    private fun update(change: SourcesUiState.() -> SourcesUiState) {
        mutableState.value = mutableState.value.change()
    }

    private fun updateLink(change: LinkSearch.() -> LinkSearch) {
        update { link?.let { copy(link = it.change()) } ?: this }
    }
}
