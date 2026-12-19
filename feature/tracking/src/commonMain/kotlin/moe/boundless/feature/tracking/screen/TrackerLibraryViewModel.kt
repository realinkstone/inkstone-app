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
import moe.boundless.core.common.SearchHandoff
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.RemoteLibraryItem
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.model.tracking.TrackerScoreFormat
import moe.boundless.data.library.TrackerScores
import moe.boundless.data.tracking.TrackingService
import moe.boundless.feature.tracking.AutomationReport
import moe.boundless.feature.tracking.TrackAutomation

/**
 * State holder of the Tracker Library page: the reader's whole list at one tracker by status, with a search, which titles are linked
 * to the Library, looking a title up in the sources to add it, and linking every Library title that matches an entry exactly.
 */
public class TrackerLibraryViewModel internal constructor(
    private val tracker: TrackerId,
    private val service: TrackingService,
    private val automation: TrackAutomation,
    private val searchHandoff: SearchHandoff,
    private val scores: TrackerScores,
    private val dispatchers: DispatcherProvider,
) : ScreenViewModel<TrackerLibraryUiState, TrackerLibraryEvent>() {
    private val mutableState = MutableStateFlow(TrackerLibraryUiState(tracker = tracker))
    override val state: StateFlow<TrackerLibraryUiState> = mutableState.asStateFlow()
    private val ids = IdSequence()
    private var remote: List<RemoteLibraryItem> = emptyList()
    private val scoreFormat = TrackerScoreFormat.of(tracker)

    // Links are account wide and the Boundless Player shares the account: only titles this app holds count as linked.
    @kotlin.concurrent.Volatile
    private var held: Map<SeriesRef, Boolean> = emptyMap()

    init {
        load(force = false)
        viewModelScope.launch(dispatchers.default) {
            service.state.collect {
                resolveHeld()
                rebuild()
            }
        }
    }

    override fun onEvent(event: TrackerLibraryEvent) {
        when (event) {
            TrackerLibraryEvent.Refresh -> {
                load(force = true)
            }

            is TrackerLibraryEvent.SelectFilter -> {
                mutableState.update { it.copy(filter = event.status) }
                rebuild()
            }

            is TrackerLibraryEvent.SetQuery -> {
                mutableState.update { it.copy(query = event.text) }
                rebuild()
            }

            is TrackerLibraryEvent.FindInSources -> {
                val item = remote.firstOrNull { it.remoteId == event.remoteId } ?: return
                searchHandoff.request(item.title)
                navigate(TrackerLibraryDestination.ShowSearch)
            }

            is TrackerLibraryEvent.OpenSeries -> {
                val series = linkedSeries()[event.remoteId] ?: return
                navigate(TrackerLibraryDestination.OpenSeries(series))
            }

            TrackerLibraryEvent.LinkMatches -> {
                linkMatches()
            }

            is TrackerLibraryEvent.MessageShown -> {
                mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }

            is TrackerLibraryEvent.NavHandled -> {
                mutableState.update { if (it.navRequest?.id == event.id) it.copy(navRequest = null) else it }
            }
        }
    }

    private fun load(force: Boolean) {
        mutableState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch(dispatchers.default) {
            when (val read = service.remoteLibrary(tracker, force)) {
                is Outcome.Failure -> {
                    mutableState.update { it.copy(isLoading = false, error = read.error.message) }
                }

                is Outcome.Success -> {
                    remote = read.value
                    held = emptyMap()
                    resolveHeld()
                    mutableState.update { it.copy(isLoading = false, error = null) }
                    rebuild()
                }
            }
        }
    }

    private fun linkMatches() {
        if (mutableState.value.matching) return
        mutableState.update { it.copy(matching = true) }
        viewModelScope.launch(dispatchers.default) {
            val report = automation.linkMatches(tracker)
            mutableState.update { it.copy(matching = false, message = UserMessage(ids.next(), summary(report))) }
            rebuild()
        }
    }

    private fun summary(report: AutomationReport): String =
        when {
            report.linked > 0 && report.failed == 0 -> "Linked ${report.linked} ${if (report.linked == 1) "title" else "titles"}."
            report.linked > 0 -> "Linked ${report.linked}, ${report.failed} could not be linked."
            report.failed > 0 -> "Nothing was linked, ${report.failed} could not be reached."
            else -> "No Library title has a perfect match here yet."
        }

    private suspend fun resolveHeld() {
        val next = HashMap(held)
        for (link in service.state.value.links) {
            if (link.tracker == tracker.storedName && link.series !in next) next[link.series] = scores.isSaved(link.series)
        }
        held = next
    }

    private fun linkedSeries() =
        service.state.value.links.filter { it.tracker == tracker.storedName && held[it.series] != false }.associate {
            it.trackerMediaId to
                it.series
        }

    private fun rebuild() {
        val linked = linkedSeries()
        val all =
            remote.map { item ->
                TrackerLibraryItem(
                    remoteId = item.remoteId,
                    title = item.title,
                    coverUrl = item.coverUrl,
                    status = item.status,
                    progress = item.progress,
                    totalChapters = item.totalChapters,
                    scoreText = scoreFormat.label(item.score),
                    format = item.format,
                    linked = linked[item.remoteId],
                )
            }
        mutableState.update { current ->
            val query = current.query.trim()
            val shown =
                all
                    .filter { current.filter == null || it.status == current.filter }
                    .filter {
                        query.isEmpty() || it.title.contains(query, ignoreCase = true) ||
                            remoteNames(it.remoteId).any { n -> n.contains(query, ignoreCase = true) }
                    }.sortedBy { it.title.lowercase() }
            current.copy(
                items = shown,
                chips =
                    listOf(TrackerStatusChip(null, all.size)) +
                        tracker.statuses.map { status -> TrackerStatusChip(status, all.count { it.status == status }) },
                total = all.size,
                linkedCount = all.count { it.linked != null },
            )
        }
    }

    private fun remoteNames(remoteId: String): List<String> = remote.firstOrNull { it.remoteId == remoteId }?.altTitles.orEmpty()

    private fun navigate(destination: TrackerLibraryDestination) {
        mutableState.update { it.copy(navRequest = NavRequest(ids.next(), destination)) }
    }
}
