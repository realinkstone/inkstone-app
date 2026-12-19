package moe.boundless.feature.library.missing

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryFilters
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.libraryKey
import moe.boundless.core.model.library.missing.MissingSourceMatcher
import moe.boundless.core.model.library.missing.RepoSource
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.sources.SavedRepoRepository
import moe.boundless.data.sources.SourceCatalogRepository
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.state.InstalledSourceRepository

private const val LOCAL_SOURCE_ID = "local"
private const val PAGE = 200

/**
 * State holder of the Missing Sources page: it lists the sources the Library has titles of that this device lacks, searches every saved
 * repository for each, and installs what it finds so the titles open again without a migration. A replacement under another id is
 * installed and then offered as a migration target.
 */
public class MissingSourcesViewModel internal constructor(
    private val pages: LibraryPages,
    private val installed: InstalledSourceRepository,
    private val repos: SavedRepoRepository,
    private val catalog: SourceCatalogRepository,
    private val installer: SourceInstaller,
    private val dispatchers: DispatcherProvider,
) : ScreenViewModel<MissingSourcesUiState, MissingSourcesEvent>() {
    private val mutableState = MutableStateFlow(MissingSourcesUiState())
    override val state: StateFlow<MissingSourcesUiState> = mutableState.asStateFlow()

    // What the last search found, by the id of the missing source: the listing to install and the repository it came from.
    private var offers: Map<String, RepoSource> = emptyMap()
    private var job: Job? = null
    private var nextRequest = 1L

    init {
        scan()
    }

    override fun onEvent(event: MissingSourcesEvent) {
        when (event) {
            MissingSourcesEvent.Rescan -> {
                scan()
            }

            is MissingSourcesEvent.Install -> {
                install(listOf(event.sourceId))
            }

            MissingSourcesEvent.InstallAll -> {
                install(
                    mutableState.value.rows
                        .filter { it.fixesInPlace && it.canInstall }
                        .map { it.sourceId },
                )
            }

            is MissingSourcesEvent.Migrate -> {
                migrate(event.sourceId)
            }

            is MissingSourcesEvent.MigrateHandled -> {
                mutableState.update { if (it.migrate?.id == event.id) it.copy(migrate = null) else it }
            }
        }
    }

    private fun scan() {
        if (mutableState.value.rows.any { it.status == MissingRowStatus.Installing }) return
        job?.cancel()
        job = viewModelScope.launch { refresh() }
    }

    private suspend fun refresh() {
        mutableState.update { it.copy(phase = MissingSourcesPhase.Scanning, error = null) }
        val here = installed.installed.first().mapTo(HashSet()) { it.id }
        val missing =
            when (val read = pages.sourceOptions()) {
                is Outcome.Failure -> return fail(read.error.message)
                is Outcome.Success -> read.value.filter { it.sourceId !in here && it.sourceId != LOCAL_SOURCE_ID }
            }
        val saved = repos.repos.first()
        val listed = if (missing.isEmpty()) emptyList() else search(saved.map { it.url to it.name })
        val candidates = listed.flatMap { it.second }
        val found = HashMap<String, RepoSource>()
        val rows =
            missing.map { option ->
                val match = MissingSourceMatcher.match(option.sourceId, option.label, candidates)
                if (match !=
                    null
                ) {
                    candidates.firstOrNull { it.repoUrl == match.repoUrl && it.listing.id == match.sourceId }?.let {
                        found[option.sourceId] =
                            it
                    }
                }
                MissingSourceRow(
                    sourceId = option.sourceId,
                    label = option.label,
                    titleCount = option.titleCount,
                    match = match,
                    replacementInstalled = match != null && match.sourceId in here,
                )
            }
        offers = found
        mutableState.update {
            it.copy(
                phase = MissingSourcesPhase.Ready,
                rows = rows,
                repoCount = saved.size,
                unreachable = listed.count { (answered, _) -> !answered },
            )
        }
    }

    // Each repository is asked once, together; one that does not answer is counted and the rest still count.
    private suspend fun search(saved: List<Pair<String, String>>): List<Pair<Boolean, List<RepoSource>>> =
        coroutineScope {
            saved
                .map { (url, name) ->
                    async(dispatchers.io) {
                        when (val read = catalog.fetchSources(url)) {
                            is Outcome.Success -> true to read.value.map { RepoSource(url, name, it) }
                            is Outcome.Failure -> false to emptyList()
                        }
                    }
                }.awaitAll()
        }

    private fun install(ids: List<String>) {
        if (ids.isEmpty() || mutableState.value.rows.any { it.status == MissingRowStatus.Installing }) return
        job?.cancel()
        job =
            viewModelScope.launch {
                for (id in ids) {
                    val offer = offers[id] ?: continue
                    change(id) { it.copy(status = MissingRowStatus.Installing, error = null) }
                    when (val done = installer.install(offer.repoUrl, offer.listing)) {
                        is Outcome.Success -> change(id) { it.copy(status = MissingRowStatus.Idle) }
                        is Outcome.Failure -> change(id) { it.copy(status = MissingRowStatus.Failed, error = done.error.message) }
                    }
                }
                // A fixed source is no longer missing, so the list is read again; a failed row keeps its message.
                val failed =
                    mutableState.value.rows
                        .filter { it.status == MissingRowStatus.Failed }
                        .associate { it.sourceId to it.error }
                refresh()
                if (failed.isNotEmpty()) {
                    mutableState.update { state ->
                        state.copy(
                            rows =
                                state.rows.map { row ->
                                    failed[row.sourceId]?.let { row.copy(status = MissingRowStatus.Failed, error = it) }
                                        ?: row
                                },
                        )
                    }
                }
            }
    }

    private fun change(
        id: String,
        edit: (MissingSourceRow) -> MissingSourceRow,
    ) {
        mutableState.update { state -> state.copy(rows = state.rows.map { if (it.sourceId == id) edit(it) else it }) }
    }

    private fun migrate(sourceId: String) {
        val row = mutableState.value.rows.firstOrNull { it.sourceId == sourceId && it.canMigrate } ?: return
        val target = row.match?.sourceId ?: return
        viewModelScope.launch {
            val keys = ArrayList<String>()
            var cursor: LibraryCursor? = null
            do {
                val query = LibraryQuery(filters = LibraryFilters(sourceIds = setOf(sourceId)))
                val page = (pages.page(query, cursor, PAGE) as? Outcome.Success)?.value ?: break
                page.rows.mapTo(keys) { libraryKey(it.series) }
                cursor = page.next
            } while (cursor != null)
            if (keys.isEmpty()) return@launch
            mutableState.update { it.copy(migrate = MissingMigrateRequest(nextRequest++, keys, target)) }
        }
    }

    private fun fail(message: String?) {
        mutableState.update { it.copy(phase = MissingSourcesPhase.Failed, error = message) }
    }
}
