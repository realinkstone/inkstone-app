package moe.boundless.feature.tracking.screen

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.tracking.TrackFormats
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.model.tracking.TrackerLinks
import moe.boundless.core.model.tracking.TrackerScoreFormat
import moe.boundless.data.tracking.TrackChapter
import moe.boundless.data.tracking.TrackingService
import moe.boundless.data.tracking.TrackingState

/**
 * State holder of the tracking card of one title: the connected trackers, the link of each, the last entry seen, and the sheets to
 * link, edit and remove. The page around it tells it the chapters and the databases' ids. It never reads the chapters itself.
 */
public class TrackCardViewModel internal constructor(
    private val series: SeriesRef,
    private val service: TrackingService,
    private val dispatchers: DispatcherProvider,
) : ScreenViewModel<TrackCardUiState, TrackCardEvent>() {
    private val mutableState = MutableStateFlow(TrackCardUiState())
    override val state: StateFlow<TrackCardUiState> = mutableState.asStateFlow()
    private val ids = IdSequence()
    private var chapters: List<TrackChapter> = emptyList()
    private var totalChapters: Int? = null
    private var novel = false
    private var crossIds: Map<TrackerId, String> = emptyMap()
    private var latest = TrackingState()

    init {
        viewModelScope.launch(dispatchers.default) {
            service.state.collect { tracking ->
                latest = tracking
                publish()
            }
        }
        viewModelScope.launch(dispatchers.default) { service.refresh(series) }
    }

    override fun onEvent(event: TrackCardEvent) {
        when (event) {
            is TrackCardEvent.Chapters -> {
                chapters = event.chapters
                totalChapters = event.totalChapters
                novel = event.novel
            }

            is TrackCardEvent.CrossIds -> {
                crossIds = event.ids
                publish()
            }

            is TrackCardEvent.OpenSearch -> {
                openSearch(event)
            }

            is TrackCardEvent.Search -> {
                search(event.query)
            }

            is TrackCardEvent.Pick -> {
                pick(event)
            }

            TrackCardEvent.CloseSearch -> {
                mutableState.update { if (it.search?.linking != null) it else it.copy(search = null) }
            }

            is TrackCardEvent.OpenEditor -> {
                mutableState.update { it.copy(editing = event.tracker) }
            }

            TrackCardEvent.CloseEditor -> {
                mutableState.update { it.copy(editing = null) }
            }

            is TrackCardEvent.Edit -> {
                edit(event)
            }

            is TrackCardEvent.Unlink -> {
                run(unlinkedMessage(event.tracker)) { service.unlink(series, event.tracker) }
            }

            is TrackCardEvent.AskRemoval -> {
                mutableState.update { it.copy(pendingRemoval = event.tracker) }
            }

            TrackCardEvent.DismissRemoval -> {
                mutableState.update { it.copy(pendingRemoval = null) }
            }

            TrackCardEvent.ConfirmRemoval -> {
                removal()
            }

            TrackCardEvent.LinkAll -> {
                linkAll()
            }

            TrackCardEvent.Refresh -> {
                viewModelScope.launch(dispatchers.default) { service.refresh(series, force = true) }
            }

            is TrackCardEvent.OpenTrackerPage -> {
                openTrackerPage(event.tracker)
            }

            is TrackCardEvent.MessageShown -> {
                mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }

            is TrackCardEvent.NavHandled -> {
                mutableState.update { if (it.navRequest?.id == event.id) it.copy(navRequest = null) else it }
            }
        }
    }

    private fun openSearch(event: TrackCardEvent.OpenSearch) {
        mutableState.update { it.copy(search = TrackSearchState(event.tracker, event.query, loading = event.query.isNotBlank())) }
        if (event.query.isNotBlank()) search(event.query)
    }

    private fun search(query: String) {
        val current = mutableState.value.search ?: return
        mutableState.update {
            it.copy(
                search =
                    current.copy(
                        query = query,
                        loading = query.isNotBlank(),
                        error = null,
                        results = if (query.isBlank()) emptyList() else current.results,
                    ),
            )
        }
        if (query.isBlank()) return
        viewModelScope.launch(dispatchers.default) {
            val found = service.search(current.tracker, query)
            mutableState.update { state ->
                val now = state.search
                // A slower answer to an older query never replaces the newer one.
                if (now == null || now.tracker != current.tracker || now.query != query) {
                    state
                } else {
                    when (found) {
                        is Outcome.Failure -> {
                            state.copy(search = now.copy(loading = false, error = found.error.message))
                        }

                        is Outcome.Success -> {
                            state.copy(
                                search = now.copy(loading = false, results = TrackFormats.ordered(found.value, novel)),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun pick(event: TrackCardEvent.Pick) {
        val current = mutableState.value.search ?: return
        if (current.linking != null) return
        mutableState.update { it.copy(search = current.copy(linking = event.result.remoteId)) }
        viewModelScope.launch(dispatchers.default) {
            when (val done = service.bind(series, current.tracker, event.result.remoteId, chapters)) {
                is Outcome.Failure -> {
                    mutableState.update { it.copy(search = current.copy(linking = null, error = done.error.message)) }
                }

                is Outcome.Success -> {
                    mutableState.update { it.copy(search = null) }
                    tell("Linked to ${current.tracker.displayName}.")
                }
            }
        }
    }

    private fun edit(event: TrackCardEvent.Edit) {
        if (event.patch.isEmpty) return
        viewModelScope.launch(dispatchers.default) {
            val done = service.update(series, event.tracker, event.patch)
            if (done is Outcome.Failure) tell(done.error.message)
        }
    }

    private fun removal() {
        val tracker = mutableState.value.pendingRemoval ?: return
        mutableState.update { it.copy(pendingRemoval = null, editing = null) }
        run("Removed from ${tracker.displayName}.") { service.remove(series, tracker) }
    }

    private fun linkAll() {
        viewModelScope.launch(dispatchers.default) {
            val results = service.linkAll(series, crossIds, chapters)
            val failed = results.filter { it.second != null }
            tell(
                when {
                    results.isEmpty() -> "Nothing to link."
                    failed.isEmpty() -> "Linked to ${results.joinToString(", ") { it.first.displayName }}."
                    else -> "Could not link ${failed.joinToString(", ") { it.first.displayName }}: ${failed.first().second}"
                },
            )
        }
    }

    private fun openTrackerPage(tracker: TrackerId) {
        val link = latest.linksOf(series).firstOrNull { it.tracker == tracker.storedName } ?: return
        val url = TrackerLinks.mediaUrl(tracker, link.trackerMediaId)
        mutableState.update { it.copy(navRequest = NavRequest(ids.next(), TrackCardDestination.OpenBrowser(url))) }
    }

    private fun unlinkedMessage(tracker: TrackerId) = "Unlinked from ${tracker.displayName}."

    private fun run(
        success: String,
        block: suspend () -> Outcome<Unit>,
    ) {
        viewModelScope.launch(dispatchers.default) {
            when (val done = block()) {
                is Outcome.Failure -> tell(done.error.message)
                is Outcome.Success -> tell(success)
            }
        }
    }

    private fun tell(text: String) {
        mutableState.update { it.copy(message = UserMessage(ids.next(), text)) }
    }

    private fun publish() {
        val tracking = latest
        val rows =
            TrackerId.entries.mapNotNull { tracker ->
                val connection = tracking.connections[tracker] ?: return@mapNotNull null
                val link = tracking.linksOf(series).firstOrNull { it.tracker == tracker.storedName }
                TrackCardRow(
                    tracker = tracker,
                    needsReauth = connection.needsReauth,
                    mediaId = link?.trackerMediaId,
                    mediaUrl = link?.let { TrackerLinks.mediaUrl(tracker, it.trackerMediaId) },
                    entry = tracking.entryOf(series, tracker),
                    scoreFormat = TrackerScoreFormat.of(tracker, tracking.scoreSteps[tracker]),
                )
            }
        val candidates =
            TrackerId.entries.filter { tracker ->
                crossIds[tracker] != null &&
                    tracker != TrackerId.Bangumi &&
                    tracking.connections[tracker]?.needsReauth == false &&
                    tracking.linksOf(series).none { it.tracker == tracker.storedName }
            }
        mutableState.update {
            it.copy(signedIn = tracking.signedIn, rows = rows, refreshing = series in tracking.refreshing, linkAllCandidates = candidates)
        }
    }
}
