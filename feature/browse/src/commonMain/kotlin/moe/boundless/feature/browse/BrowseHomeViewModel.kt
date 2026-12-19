package moe.boundless.feature.browse

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.browse.paging.FirstLoadSpan
import moe.boundless.feature.browse.paging.toBrowseItem

/**
 * State holder of the Browse tab: the enabled sources in the reader's order, each marked locked when the restricted
 * content lock closes it. A locked source still shows, and opening it explains instead of loading (design section 5.4).
 */
public class BrowseHomeViewModel internal constructor(
    installed: InstalledSourceRepository,
    content: ContentAccess,
    tracer: Tracer,
    dispatchers: DispatcherProvider,
    appearance: AppearancePreferences? = null,
) : ScreenViewModel<BrowseHomeUiState, BrowseHomeEvent>() {
    private val mutableState = MutableStateFlow(BrowseHomeUiState())
    override val state: StateFlow<BrowseHomeUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()
    private val firstLoad = FirstLoadSpan(tracer, TraceNames.SCREEN_BROWSE_HOME)

    init {
        viewModelScope.launch {
            val look: Flow<AppearanceSettings?> = appearance?.settings ?: flowOf(null)
            combine(installed.installed, content.rules, look) { list, rules, settings ->
                // The first source of an id wins: the grid is keyed by id. The installed list is already pinned first.
                val sources =
                    list
                        .distinctBy { it.id }
                        .filter { it.enabled && it.browsable }
                        .map { it.toBrowseItem(locked = rules.isSourceLocked(it)) }
                sources to settings
            }.flowOn(dispatchers.default).collect { (sources, settings) ->
                val browsable = sources.count { source -> !source.locked }
                // All Sources is offered when the setting is on (it is unless turned off) and a source can be read.
                val offered = (settings?.showAllSources ?: true) && browsable > 0
                mutableState.update {
                    val kept = stillShown(it.selected, sources, offered)
                    // The first read opens on All Sources when Open Browse On says so.
                    val opening =
                        if (!it.isLoaded && offered &&
                            settings?.browseStart?.opensAllSources(browsable, true) == true
                        ) {
                            BrowsePill.All
                        } else {
                            kept
                        }
                    it.copy(sources = sources, isLoaded = true, selected = opening, allSourcesOffered = offered)
                }
                firstLoad.end()
            }
        }
    }

    // A selected source that was switched off or removed, or All Sources once it is no longer offered, leaves nothing to show, so the
    // Boundless page takes over.
    private fun stillShown(
        selected: BrowsePill,
        sources: List<BrowseSourceItem>,
        allSourcesOffered: Boolean,
    ): BrowsePill =
        when {
            selected is BrowsePill.Source && sources.none { it.id == selected.sourceId } -> BrowsePill.Info
            selected == BrowsePill.All && !allSourcesOffered -> BrowsePill.Info
            else -> selected
        }

    override fun onEvent(event: BrowseHomeEvent) {
        when (event) {
            is BrowseHomeEvent.SelectPill -> {
                val pill = event.pill
                mutableState.update { state ->
                    val known = pill !is BrowsePill.Source || state.sources.any { it.id == pill.sourceId }
                    if (known) state.copy(selected = pill) else state
                }
            }

            is BrowseHomeEvent.OpenSource -> {
                val request = NavRequest(ids.next(), BrowseHomeDestination.OpenSource(event.sourceId))
                mutableState.update { it.copy(navRequest = request) }
            }

            is BrowseHomeEvent.NavHandled -> {
                mutableState.update { if (it.navRequest?.id == event.id) it.copy(navRequest = null) else it }
            }
        }
    }

    override fun onCleared() {
        firstLoad.end()
        super.onCleared()
    }
}
