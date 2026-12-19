package moe.boundless.feature.browse.catalog

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.sources.catalog.CatalogFilter
import moe.boundless.data.sources.catalog.CatalogIdentity
import moe.boundless.data.sources.catalog.CatalogStore
import moe.boundless.data.sources.catalog.WantedName
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.time.Duration.Companion.milliseconds

/** What the grid opens with: an order and a tag (blank for none). */
public data class CatalogueGridRequest(
    val order: CatalogOrder,
    val tag: String,
)

/**
 * The full grid of the merged catalogue: pages of [PAGE] works read from the store as the reader scrolls, with a search, a kind
 * and an order. Reads only what is stored; the All Sources page is what fetches. Everything below belongs to [lane].
 */
public class CatalogueGridViewModel internal constructor(
    request: CatalogueGridRequest,
    private val store: CatalogStore,
    installed: InstalledSourceRepository,
    content: ContentAccess,
    private val identity: CatalogIdentity,
    dispatchers: DispatcherProvider,
) : ScreenViewModel<CatalogueGridUiState, CatalogueGridEvent>() {
    private val mutableState = MutableStateFlow(CatalogueGridUiState(order = request.order, tag = request.tag.trim()))
    override val state: StateFlow<CatalogueGridUiState> = mutableState.asStateFlow()

    private val lane = dispatchers.default.limitedParallelism(1)
    private val ids = IdSequence()
    private val revealed = HashSet<String>()
    private var scope: CatalogScope? = null

    // Works read so far, as groups; cards are folded from these again when a cover is revealed.
    private val copies = ArrayList<moe.boundless.core.model.catalog.CatalogCopy>()
    private var offset = 0
    private var generation = 0
    private var loadJob: Job? = null
    private var queryJob: Job? = null

    init {
        viewModelScope.launch(lane) {
            combine(installed.installed, content.rules) { list, rules -> list to rules }.collect { (list, rules) ->
                val next = CatalogScope(list, rules)
                // A write that changes neither the sources read nor the rules must not throw the reader back to page one.
                if (next.sameAs(scope)) return@collect
                scope = next
                restart()
            }
        }
    }

    init {
        viewModelScope.launch(lane) {
            // A name joined to another changes the groups: what is on screen is read again in place, not from the top.
            identity.learned.collect { refreshLoaded() }
        }
    }

    override fun onEvent(event: CatalogueGridEvent) {
        viewModelScope.launch(lane) {
            val now = mutableState.value
            when (event) {
                is CatalogueGridEvent.SetQuery -> {
                    if (event.query == now.query) return@launch
                    mutableState.value = now.copy(query = event.query)
                    queryJob?.cancel()
                    queryJob =
                        viewModelScope.launch(lane) {
                            delay(QUERY_DELAY)
                            restart()
                        }
                }

                is CatalogueGridEvent.SetKind -> {
                    if (event.kind == now.kind) return@launch
                    mutableState.value = now.copy(kind = event.kind)
                    restart()
                }

                is CatalogueGridEvent.SetOrder -> {
                    if (event.order == now.order) return@launch
                    mutableState.value = now.copy(order = event.order)
                    restart()
                }

                CatalogueGridEvent.ClearTag -> {
                    if (now.tag.isEmpty()) return@launch
                    mutableState.value = now.copy(tag = "")
                    restart()
                }

                CatalogueGridEvent.LoadMore -> {
                    loadMore()
                }

                is CatalogueGridEvent.Open -> {
                    mutableState.value =
                        now.copy(navRequest = NavRequest(ids.next(), CatalogueDestination.OpenSeries(event.card.series)))
                }

                is CatalogueGridEvent.Reveal -> {
                    if (revealed.add(event.card.id)) republish()
                }

                CatalogueGridEvent.NavHandled -> {
                    mutableState.value = now.copy(navRequest = null)
                }
            }
        }
    }

    private fun filter(): CatalogFilter? {
        val current = scope ?: return null
        val now = mutableState.value
        return CatalogFilter(current.ids, now.kind.medium(), now.query, now.tag)
    }

    private fun restart() {
        generation += 1
        loadJob?.cancel()
        copies.clear()
        offset = 0
        mutableState.value = mutableState.value.copy(cards = emptyList(), endReached = false, isLoadingMore = false)
        val started = generation
        loadJob =
            viewModelScope.launch(lane) {
                val filter = filter() ?: return@launch
                val total = store.count(filter)
                if (started != generation) return@launch
                mutableState.value = mutableState.value.copy(total = total)
                load(started)
            }
    }

    private fun loadMore() {
        val now = mutableState.value
        if (!now.isLoaded || now.endReached || now.isLoadingMore || loadJob?.isActive == true) return
        val started = generation
        loadJob = viewModelScope.launch(lane) { load(started) }
    }

    private suspend fun load(started: Int) {
        val filter = filter() ?: return
        mutableState.value = mutableState.value.copy(isLoadingMore = true)
        val page = store.page(filter, mutableState.value.order.sort(), offset, PAGE)
        if (started != generation) return
        val groups = page.mapTo(HashSet()) { it.groupKey }.size
        offset += groups
        copies += page
        mutableState.value = mutableState.value.copy(isLoaded = true, isLoadingMore = false, endReached = groups < PAGE)
        republish()
    }

    // The works read so far, read again as they stand now, so a merge shows without sending the reader back to the first page.
    private suspend fun refreshLoaded() {
        val filter = filter() ?: return
        if (!mutableState.value.isLoaded || offset == 0) return
        val started = generation
        val fresh = store.page(filter, mutableState.value.order.sort(), 0, offset)
        if (started != generation) return
        val total = store.count(filter)
        if (started != generation) return
        copies.clear()
        copies += fresh
        offset = fresh.mapTo(HashSet()) { it.groupKey }.size
        mutableState.value = mutableState.value.copy(total = total)
        republish()
    }

    private fun republish() {
        val current = scope ?: return
        val cards = current.cards(copies, revealed)
        mutableState.value = mutableState.value.copy(cards = cards)
        // The titles on show are asked of the title databases in the background; a merge comes back through [identity].
        if (cards.isNotEmpty()) identity.want(cards.distinctBy { it.title to it.novel }.map { WantedName(it.title, it.novel) })
    }

    private companion object {
        const val PAGE = 36
        val QUERY_DELAY = 300.milliseconds
    }
}
