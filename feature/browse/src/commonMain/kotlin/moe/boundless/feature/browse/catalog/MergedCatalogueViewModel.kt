package moe.boundless.feature.browse.catalog

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.design.CatalogueLayout
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.sources.catalog.CatalogCrawl
import moe.boundless.data.sources.catalog.CatalogFilter
import moe.boundless.data.sources.catalog.CatalogIdentity
import moe.boundless.data.sources.catalog.CatalogSort
import moe.boundless.data.sources.catalog.CatalogStore
import moe.boundless.data.sources.catalog.WantedName
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.time.Duration.Companion.seconds

/**
 * The All Sources page (docs/design/merged-catalogue.md): the merged rows, painted from the stored catalogue at once. The catalogue is
 * filled by the background crawl ([CatalogCrawl]), not by this page: opening it only asks the crawl for the first pages, and the
 * rows are read again as the crawl writes, at most every [RELOAD_GAP] while it builds and at once when it is idle.
 * Everything below belongs to [lane].
 */
public class MergedCatalogueViewModel internal constructor(
    private val store: CatalogStore,
    private val crawl: CatalogCrawl,
    installed: InstalledSourceRepository,
    content: ContentAccess,
    appearance: AppearancePreferences,
    private val identity: CatalogIdentity,
    dispatchers: DispatcherProvider,
) : ScreenViewModel<MergedCatalogueUiState, MergedCatalogueEvent>() {
    private val mutableState = MutableStateFlow(MergedCatalogueUiState())
    override val state: StateFlow<MergedCatalogueUiState> = mutableState.asStateFlow()

    private val lane = dispatchers.default.limitedParallelism(1)
    private val ids = IdSequence()
    private val revealed = HashSet<String>()
    private var scope: CatalogScope? = null
    private var kind = CatalogKind.All
    private var reloadJob: Job? = null
    private var reloadQueued = false
    private var reloadTurn = 0
    private var building = false
    private var reloadsSinceGenres = 0
    private var layout = CatalogueLayout.Default

    init {
        viewModelScope.launch(lane) {
            combine(installed.installed, content.rules) { list, rules -> list to rules }.collect { (list, rules) ->
                val first = scope == null
                scope = CatalogScope(list, rules)
                reload()
                if (first) crawl.requestFirstPages()
            }
        }
        viewModelScope.launch(lane) {
            // A name joined to another changes the groups: the rows are read again.
            identity.learned.collect { reload() }
        }
        viewModelScope.launch(lane) {
            // A choice about the rows reads them again at once: the rows shown, how many genres, how long a row is.
            appearance.settings.map { it.catalogue }.distinctUntilChanged().collect { chosen ->
                layout = chosen
                mutableState.value = mutableState.value.copy(layout = chosen)
                reloadsSinceGenres = GENRES_EVERY
                reload()
            }
        }
        viewModelScope.launch(lane) {
            crawl.progress.collect { progress ->
                val was = building
                building = progress.building
                mutableState.value = mutableState.value.copy(progress = progress)
                // Idle (or just finished): the rows are read at once. Building: a few seconds apart.
                if (building) {
                    scheduleReload()
                } else if (was || mutableState.value.isLoaded) {
                    reload()
                }
            }
        }
    }

    override fun onEvent(event: MergedCatalogueEvent) {
        viewModelScope.launch(lane) {
            when (event) {
                MergedCatalogueEvent.Refresh -> {
                    crawl.refreshFirstPagesNow()
                }

                is MergedCatalogueEvent.SetKind -> {
                    if (kind != event.kind) {
                        kind = event.kind
                        mutableState.value = mutableState.value.copy(kind = kind)
                        reload()
                    }
                }

                is MergedCatalogueEvent.Open -> {
                    navigate(CatalogueDestination.OpenSeries(event.card.series))
                }

                is MergedCatalogueEvent.Reveal -> {
                    if (revealed.add(event.card.id)) reload()
                }

                is MergedCatalogueEvent.SeeAll -> {
                    navigate(CatalogueDestination.OpenGrid(event.sort, event.tag))
                }

                MergedCatalogueEvent.NavHandled -> {
                    mutableState.value = mutableState.value.copy(navRequest = null)
                }
            }
        }
    }

    private fun navigate(destination: CatalogueDestination) {
        mutableState.value = mutableState.value.copy(navRequest = NavRequest(ids.next(), destination))
    }

    // The crawl writes in bursts; the rows are read again at most every RELOAD_GAP, the last write always included.
    private fun scheduleReload() {
        if (reloadJob?.isActive == true) {
            reloadQueued = true
            return
        }
        reloadJob =
            viewModelScope.launch(lane) {
                reload()
                delay(RELOAD_GAP)
                if (reloadQueued) {
                    reloadQueued = false
                    reload()
                }
            }
    }

    // What the shown rows were read at. A burst that wrote nothing new, for the same scope, kind and reveals, reads nothing.
    private class LoadedAt(
        val scope: CatalogScope,
        val kind: CatalogKind,
        val revealed: Int,
        val writes: Long,
        val layout: CatalogueLayout,
    )

    private var rowsAt: LoadedAt? = null
    private var genresAt: LoadedAt? = null

    private suspend fun reload() {
        val current = scope ?: return
        // The store calls suspend, so reloads can overlap; only the newest one may paint.
        val turn = ++reloadTurn
        val shownKind = kind
        val shownLayout = layout
        val at = LoadedAt(current, shownKind, revealed.size, store.writes, shownLayout)
        if (rowsAt.sameAs(at) && genresAt.sameAs(at) && mutableState.value.isLoaded) return
        val filter = CatalogFilter(current.ids, shownKind.medium())
        if (!rowsAt.sameAs(at)) {
            // A row switched off is not read at all.
            val size = shownLayout.rowSize
            val latest = if (shownLayout.showLatest) row(current, filter, CatalogSort.Latest, size) else emptyList()
            val popular = if (shownLayout.showPopular) row(current, filter, CatalogSort.Popular, size) else emptyList()
            val catalogue = if (shownLayout.showYourCatalogue) row(current, filter, CatalogSort.Name, size) else emptyList()
            val count = store.count(filter)
            if (turn != reloadTurn) return
            val sameKind = rowsAt?.kind == shownKind
            rowsAt = at
            // The rows paint first; the genre rows of another kind are dropped, the same kind's stay until the new ones are read.
            mutableState.value =
                mutableState.value.copy(
                    isLoaded = true,
                    kind = shownKind,
                    latest = latest,
                    popular = popular,
                    catalogue = catalogue,
                    catalogueCount = count,
                    genres = if (sameKind) mutableState.value.genres else emptyList(),
                    sourceCount = current.readable.size,
                )
        }
        askAbout(mutableState.value.let { it.latest + it.popular + it.catalogue })
        if (genresAt.sameAs(at)) return
        // Counting every tag is the dearest read; while the crawl writes, it is done every few reloads, and at once when it is idle.
        reloadsSinceGenres += 1
        if (building && genresAt != null && sameKindAndScope(genresAt, at) && reloadsSinceGenres < GENRES_EVERY) return
        reloadsSinceGenres = 0
        val genres =
            if (!shownLayout.showGenres) {
                emptyList()
            } else {
                store.topTags(current.ids, shownLayout.genreRows, shownKind.medium()).mapNotNull { (tag, works) ->
                    val cards = row(current, filter.copy(tag = tag), CatalogSort.Popular, shownLayout.rowSize)
                    if (cards.isEmpty()) null else CatalogGenre(tag, works, cards)
                }
            }
        if (turn != reloadTurn) return
        genresAt = at
        mutableState.value = mutableState.value.copy(genres = genres)
        askAbout(genres.flatMap { it.cards })
    }

    // The titles on show are asked of the title databases, a few at a time in the background: a title known under another name joins
    // the work of that name, and the rows are read again when one does.
    private fun askAbout(cards: List<CatalogCard>) {
        if (cards.isEmpty()) return
        identity.want(cards.distinctBy { it.title to it.novel }.map { WantedName(it.title, it.novel) })
    }

    private suspend fun row(
        current: CatalogScope,
        filter: CatalogFilter,
        sort: CatalogSort,
        size: Int,
    ): List<CatalogCard> = current.cards(store.page(filter, sort, 0, ROW_FETCH), revealed).take(size)

    private fun LoadedAt?.sameAs(other: LoadedAt): Boolean =
        this != null &&
            scope === other.scope &&
            kind == other.kind &&
            revealed == other.revealed &&
            writes == other.writes &&
            layout == other.layout

    private fun sameKindAndScope(
        old: LoadedAt?,
        other: LoadedAt,
    ): Boolean =
        old != null && old.scope === other.scope && old.kind == other.kind && old.revealed == other.revealed && old.layout == other.layout

    internal companion object {
        const val ROW_FETCH = 24
        const val GENRES_EVERY = 5
        val RELOAD_GAP = 3.seconds
    }
}
