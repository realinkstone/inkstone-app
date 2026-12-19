package moe.boundless.feature.sources.catalog

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.common.toScreenError
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.SourceListing
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.sources.SavedRepoRepository
import moe.boundless.data.sources.SourceCatalogRepository
import moe.boundless.data.sources.deriveRepoName
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.normalizeRepoUrl
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.sources.catalog.support.CatalogModel
import moe.boundless.feature.sources.catalog.support.CatalogRenderer
import moe.boundless.feature.sources.home.support.FirstLoadSpan
import moe.boundless.feature.sources.home.support.launchUninterrupted

/**
 * State holder of one repository's catalog: its listings with their installed state, a search, and install or update.
 *
 * The manifest is fetched, parsed, de-duplicated by id, gated, sorted and mapped off the main thread, and the gate and the
 * installed list are observed, so a setting changed in Settings or an install that finishes shows at once. An install
 * finishes even when the reader leaves the screen, and then shows no message (design section 4).
 */
public class RepoCatalogViewModel internal constructor(
    private val repoUrl: String,
    private val catalog: SourceCatalogRepository,
    private val savedRepos: SavedRepoRepository,
    installed: InstalledSourceRepository,
    private val installer: SourceInstaller,
    content: ContentAccess,
    tracer: Tracer,
    private val dispatchers: DispatcherProvider,
) : ScreenViewModel<RepoCatalogUiState, RepoCatalogEvent>() {
    private val repoName = deriveRepoName(repoUrl)
    private val model = MutableStateFlow(CatalogModel(repoUrl = repoUrl, repoName = repoName))
    private val mutableState = MutableStateFlow(RepoCatalogUiState(repoUrl = repoUrl, repoName = repoName))
    override val state: StateFlow<RepoCatalogUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()
    private val renderer = CatalogRenderer()
    private val firstLoad = FirstLoadSpan(tracer, TraceNames.SCREEN_REPO_CATALOG)
    private var loadJob: Job? = null
    private var loadGeneration = 0

    init {
        viewModelScope.launch {
            content.rules.collect { rules -> model.update { it.copy(rules = rules, rulesLoaded = true) } }
        }
        viewModelScope.launch {
            installed.installed.collect { list -> model.update { it.copy(installed = list, installedLoaded = true) } }
        }
        viewModelScope.launch {
            model.map { renderer.render(it) }.flowOn(dispatchers.default).collect { next ->
                mutableState.value = next
                if (next.phase != CatalogPhase.Loading) firstLoad.end()
            }
        }
        load()
    }

    override fun onEvent(event: RepoCatalogEvent) {
        when (event) {
            is RepoCatalogEvent.QueryChanged -> model.update { it.copy(query = event.text) }
            is RepoCatalogEvent.MediumFilterChanged -> model.update { it.copy(mediumFilter = event.filter) }
            is RepoCatalogEvent.LanguageOrderChanged -> model.update { it.copy(languageOrder = event.order) }
            is RepoCatalogEvent.Install -> install(event.sourceId)
            RepoCatalogEvent.Refresh -> load()
            is RepoCatalogEvent.MessageShown -> model.update { if (it.message?.id == event.id) it.copy(message = null) else it }
        }
    }

    override fun onCleared() {
        firstLoad.end()
        super.onCleared()
    }

    /** Fetches the manifest. An answer that is no longer the latest request's is dropped, however late it arrives. */
    private fun load() {
        loadJob?.cancel()
        loadGeneration += 1
        val generation = loadGeneration
        model.update { it.copy(phase = CatalogPhase.Loading, error = null) }
        loadJob =
            viewModelScope.launch {
                // The parse of a large manifest is the heavy part of the fetch, so the whole call runs off the main thread.
                val fetched =
                    withContext(dispatchers.default) {
                        when (val outcome = catalog.fetchSources(repoUrl)) {
                            // The first listing of an id wins: a lazy list keyed by id must never meet one twice.
                            is Outcome.Success -> Outcome.Success(outcome.value.distinctBy { it.id })

                            is Outcome.Failure -> outcome
                        }
                    }
                if (generation != loadGeneration) return@launch
                model.update {
                    when (fetched) {
                        is Outcome.Success -> {
                            it.copy(phase = CatalogPhase.Ready, fetched = fetched.value, error = null)
                        }

                        is Outcome.Failure -> {
                            it.copy(phase = CatalogPhase.Failed, fetched = emptyList(), error = fetched.error.toScreenError())
                        }
                    }
                }
            }
    }

    private fun install(sourceId: String) {
        val current = model.value
        if (sourceId in current.installing) return
        val listing = current.fetched.firstOrNull { it.id == sourceId } ?: return
        model.update { it.copy(installing = it.installing + sourceId) }
        viewModelScope.launchUninterrupted(
            work = { installAndRemember(listing) },
            publish = { outcome ->
                val message = installMessage(listing, outcome)
                model.update { it.copy(installing = it.installing - sourceId, message = message) }
            },
        )
    }

    /** The install, then the bookmark of a repository the reader has not saved yet: only an install that worked earns one. */
    private suspend fun installAndRemember(listing: SourceListing): Outcome<InstalledSource> {
        val outcome = installer.install(repoUrl, listing)
        if (outcome is Outcome.Success) {
            val url = normalizeRepoUrl(repoUrl)
            if (savedRepos.repos.first().none { it.url == url }) savedRepos.save(SavedRepo(url = url, name = deriveRepoName(url)))
        }
        return outcome
    }

    private fun installMessage(
        listing: SourceListing,
        outcome: Outcome<InstalledSource>,
    ): UserMessage =
        when (outcome) {
            is Outcome.Success -> UserMessage(id = ids.next(), text = "Installed ${listing.name}")
            is Outcome.Failure -> UserMessage(id = ids.next(), text = outcome.error.message, isError = true)
        }
}
