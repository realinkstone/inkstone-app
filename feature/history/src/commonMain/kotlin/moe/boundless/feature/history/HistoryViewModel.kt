package moe.boundless.feature.history

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.HistoryRemoval
import moe.boundless.core.model.library.HistorySettings
import moe.boundless.core.model.library.OfflineStart
import moe.boundless.core.model.library.forLibrary
import moe.boundless.core.preferences.CustomCovers
import moe.boundless.core.preferences.HistoryPreferences
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.preferences.TitleOverrideStore
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.TraceSpan
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.downloads.DownloadNetwork
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.library.TitleMarks
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.history.grouping.HeldRemoval
import moe.boundless.feature.history.grouping.HistoryGate
import moe.boundless.feature.history.grouping.HistoryInputs
import moe.boundless.feature.history.grouping.HistoryModel
import moe.boundless.feature.history.grouping.buildHistory
import moe.boundless.feature.history.grouping.dayOf
import moe.boundless.feature.history.open.HistoryOpening
import moe.boundless.feature.history.open.HistoryTexts
import moe.boundless.feature.history.open.OpenMode
import moe.boundless.feature.history.open.TitleOpener
import kotlin.time.Clock

/** What the two store reads of the tab answer together. */
private class Reads(
    val records: List<HistoryRecord>,
    val saved: Set<String>,
)

/**
 * State holder of the History tab (design sections 4 and 5.3): one row per title grouped by day, the saved order and grouping,
 * the facets and the search for the visit, opening and resuming, removal with one Undo on offer.
 *
 * Every change to the screen runs on one lane of the default dispatcher, one step at a time: the events of the reader and the
 * answers of the stores, so nothing here needs a lock and no grouping happens on the main thread. The state is built on the lane
 * and set on the main dispatcher.
 *
 * The screen works only while it is started. The two reads (`ReadingHistory.records`, at most 3000 rows, and the saved keys) are
 * collected only then, so a reader writing a row every few seconds over this screen costs it nothing; a start after a stop reads
 * both again and groups once.
 */
@OptIn(ExperimentalCoroutinesApi::class)
public class HistoryViewModel internal constructor(
    private val history: ReadingHistory,
    readMarks: ReadMarks,
    private val library: LibraryRepository,
    private val preferences: HistoryPreferences,
    libraryContent: LibraryContentPreferences,
    content: ContentAccess,
    installed: InstalledSourceRepository,
    runtime: SourceRuntime,
    private val titleMarks: TitleMarks,
    tracer: Tracer,
    dispatchers: DispatcherProvider,
    private val clock: Clock,
    titleOverrides: TitleOverrideStore? = null,
    customCovers: CustomCovers? = null,
    /** What kind of connection the device has, to start on Downloaded offline. Null starts nowhere. */
    private val network: DownloadNetwork? = null,
    /** The zone calendar days are read in, asked each time so a reader who travels sees the new day. */
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : ScreenViewModel<HistoryUiState, HistoryEvent>() {
    private val mutableState = MutableStateFlow(HistoryUiState())
    override val state: StateFlow<HistoryUiState> = mutableState.asStateFlow()

    private val lane = dispatchers.default.limitedParallelism(1)
    private val ids = IdSequence()

    // Used on the main thread only.
    private var firstLoad: TraceSpan? = tracer.begin(TraceNames.SCREEN_HISTORY)

    // Visibility: true from creation. The reads are collected only while it is true. Retry restarts them.
    private val started = MutableStateFlow(true)
    private val attempt = MutableStateFlow(0)

    // Everything below belongs to the lane.
    private val model = HistoryModel()
    private val opening = HistoryOpening(model, TitleOpener(runtime, readMarks), ::request, ::tell, ::publish)

    init {
        viewModelScope.launch(lane) {
            preferences.settings.distinctUntilChanged().collect { settingsChanged(it) }
        }
        viewModelScope.launch(lane) {
            combine(content.rules, libraryContent.actions) { rules, actions -> rules.forLibrary(actions) }
                .distinctUntilChanged()
                .collect {
                    model.libraryRules = it
                    gateChanged()
                }
        }
        viewModelScope.launch(lane) {
            installed.installed.collect {
                model.installed = it
                gateChanged()
            }
        }
        titleOverrides?.let { store ->
            viewModelScope.launch(lane) {
                store.overrides.distinctUntilChanged().collect { next ->
                    model.titles = next
                    recompute()
                }
            }
        }
        customCovers?.let { covers ->
            viewModelScope.launch(lane) {
                covers.covers.distinctUntilChanged().collect { next ->
                    model.covers = next
                    recompute()
                }
            }
        }
        viewModelScope.launch(lane) {
            combine(started, attempt) { on, _ -> on }
                .flatMapLatest { on -> if (on) reads() else emptyFlow() }
                .conflate()
                .collect { readsChanged(it) }
        }
    }

    override fun onEvent(event: HistoryEvent) {
        viewModelScope.launch(lane) { handle(event) }
    }

    override fun onCleared() {
        endFirstLoad()
        super.onCleared()
    }

    private suspend fun handle(event: HistoryEvent) {
        when (event) {
            is HistoryEvent.Search -> narrow { model.search = event.text }
            is HistoryEvent.SetSortOrder -> write { it.copy(sortOrder = event.order) }
            is HistoryEvent.SetGroupByDate -> write { it.copy(groupByDate = event.enabled) }
            is HistoryEvent.SetOpenDownloadedWhenOffline -> write { it.copy(openDownloadedWhenOffline = event.enabled) }
            is HistoryEvent.SetLibraryScope -> narrow { model.filters = model.filters.copy(libraryScope = event.scope) }
            is HistoryEvent.SetContentType -> narrow { model.filters = model.filters.copy(contentType = event.type) }
            is HistoryEvent.ToggleSource -> narrow { model.filters = model.filters.withSourceToggled(event.sourceId) }
            is HistoryEvent.SetDownloadedOnly -> narrow { model.filters = model.filters.copy(downloadedOnly = event.enabled) }
            HistoryEvent.ClearFilters -> clearFilters()
            is HistoryEvent.Open -> opening.open(model.openRecord(event.key), OpenMode.Open)
            is HistoryEvent.Resume -> opening.open(model.openRecord(event.key), OpenMode.Resume)
            is HistoryEvent.OpenChapter -> opening.open(model.recordOf(event.key, event.chapterId), OpenMode.Open)
            is HistoryEvent.OpenSeries -> openSeries(event.key)
            is HistoryEvent.RevealCover -> reveal(event.key)
            is HistoryEvent.ToggleExpanded -> toggleExpanded(event.key)
            is HistoryEvent.RemoveChapter -> removeChapter(model.recordOf(event.key, event.chapterId))
            is HistoryEvent.RemoveTitle -> removeTitle(model.shownRecord(event.key))
            is HistoryEvent.Clear -> clearRange(event.range)
            is HistoryEvent.UndoRemoval -> undo(event.id)
            is HistoryEvent.UndoDismissed -> forgetOffer(event.id)
            is HistoryEvent.ChooseChapter -> opening.choose(event.chapterId)
            HistoryEvent.DismissChapterChoices -> opening.dismiss()
            HistoryEvent.Retry -> retry()
            HistoryEvent.ScreenStarted -> started.value = true
            HistoryEvent.ScreenStopped -> started.value = false
            is HistoryEvent.MessageShown -> if (model.message?.id == event.id) changed { model.message = null }
            is HistoryEvent.NavHandled -> if (model.navRequest?.id == event.id) changed { model.navRequest = null }
        }
    }

    // What the stores tell

    private fun reads(): Flow<Reads> =
        combine(history.records, library.observeSavedKeys(), ::Reads).catch { cause ->
            if (cause is CancellationException) throw cause
            model.error = ScreenError(HistoryTexts.LOAD_FAILED, ErrorKind.Storage)
            publish()
        }

    private suspend fun readsChanged(reads: Reads) {
        model.records = reads.records
        model.savedKeys = reads.saved
        model.error = null
        recompute()
    }

    /** The saved settings changed. The echo of a change the holder already applied moves nothing. */
    private suspend fun settingsChanged(next: HistorySettings) {
        if (next == model.settings) return
        model.settings = next
        recompute()
    }

    /** The rules or the installed list moved. The list is rebuilt only when the decision of some title could differ. */
    private suspend fun gateChanged() {
        val rules = model.libraryRules ?: return
        val sources = model.installed ?: return
        val next = HistoryGate.of(rules, sources)
        if (next == model.gate) return
        model.gate = next
        recompute()
    }

    /**
     * Builds the list from what the holder knows and publishes it, once every store has answered and only while the screen is
     * started. A stopped screen builds nothing: the start reads both stores again and lands here once.
     */
    private suspend fun recompute() {
        if (!model.inputsReady || !started.value) return
        val downloaded = titleMarks.downloaded()
        // The model is read again after the call above, so a change that came meanwhile is in this build.
        val read = model.settings ?: return
        val gate = model.gate ?: return
        val records = model.records ?: return
        if (!started.value) return
        model.listing =
            buildHistory(
                HistoryInputs(
                    records = records,
                    savedKeys = model.savedKeys,
                    downloaded = downloaded,
                    gate = gate,
                    sortOrder = read.sortOrder,
                    groupByDate = read.groupByDate,
                    search = model.search,
                    filters = model.filters,
                    revealed = model.revealed,
                    expanded = model.expanded,
                    now = clock.now(),
                    zone = zone(),
                    titles = model.titles,
                    covers = model.covers,
                ),
            )
        publish()
        if (!offlineChecked) {
            offlineChecked = true
            viewModelScope.launch(lane) { startOnDownloadedWhenOffline() }
        }
    }

    // Once per launch, after the first list: with nothing picked, something downloaded and no connection, History starts on Downloaded.
    private var offlineChecked = false

    private suspend fun startOnDownloadedWhenOffline() {
        val connection = network ?: return
        val enabled = model.settings?.openDownloadedWhenOffline ?: return
        if (!enabled || model.filters.isNarrowing || model.search.isNotBlank()) return
        val downloaded = model.listing?.facetCounts?.downloaded ?: return
        val kind = connection.refresh()
        if (OfflineStart.shouldPreselectDownloaded(enabled, true, model.filters.isNarrowing, downloaded > 0, kind)) {
            narrow { model.filters = model.filters.copy(downloadedOnly = true) }
        }
    }

    // Events

    private suspend fun narrow(change: () -> Unit) {
        change()
        recompute()
    }

    /** Applies [change] to the settings the screen holds at once, and saves it. The store's own echo then changes nothing. */
    private suspend fun write(change: (HistorySettings) -> HistorySettings) {
        val current = model.settings ?: return
        val next = change(current)
        if (next == current) return
        model.settings = next
        viewModelScope.launch(lane) { withContext(NonCancellable) { preferences.update(change) } }
        recompute()
    }

    private suspend fun toggleExpanded(key: String) {
        if (model.shownRecord(key) == null) return
        if (!model.expanded.remove(key)) model.expanded.add(key)
        recompute()
    }

    private fun retry() {
        if (model.error == null) return
        model.error = null
        attempt.update { it + 1 }
        publish()
    }

    private suspend fun clearFilters() {
        model.filters = HistoryFilters()
        model.search = ""
        recompute()
    }

    private fun openSeries(key: String) {
        model.shownRecord(key)?.let { request(HistoryDestination.OpenSeries(it.series)) }
    }

    private suspend fun reveal(key: String) {
        if (model.shownRecord(key) != null && model.revealed.add(key)) recompute()
    }

    // Removal and Undo. The store call finishes even when the screen goes away; what is told afterwards is dropped with the scope.

    private suspend fun clearRange(range: HistoryClearRange) {
        val now = clock.now()
        val zone = zone()
        val startOfToday = dayOf(now.toEpochMilliseconds(), zone).atStartOfDayIn(zone).toEpochMilliseconds()
        removal(HistoryUndoKind.Range) { history.clear(range, now.toEpochMilliseconds(), startOfToday) }
    }

    private suspend fun removeChapter(record: HistoryRecord?) {
        if (record != null) removal(HistoryUndoKind.Chapter) { history.remove(record) }
    }

    private suspend fun removeTitle(record: HistoryRecord?) {
        if (record != null) removal(HistoryUndoKind.Title) { history.removeTitle(record.series) }
    }

    /** Runs a removal and offers its Undo, replacing an older offer. A removal that took nothing offers nothing. */
    private suspend fun removal(
        kind: HistoryUndoKind,
        remove: suspend () -> Outcome<HistoryRemoval>,
    ) {
        when (val outcome = withContext(NonCancellable) { remove() }) {
            is Outcome.Failure -> tell(outcome.error.message, isError = true)
            is Outcome.Success -> offerUndo(kind, outcome.value)
        }
    }

    private fun offerUndo(
        kind: HistoryUndoKind,
        removed: HistoryRemoval,
    ) {
        when {
            !removed.isEmpty -> changed { model.hold(ids.next(), kind, removed) }
            kind == HistoryUndoKind.Range -> tell(HistoryTexts.NOTHING_TO_CLEAR, isError = false)
        }
    }

    private suspend fun undo(id: Long) {
        val offer = model.held?.takeIf { it.offer.id == id } ?: return
        // Taken first, so a second tap while the rows go back cannot put them back twice.
        model.held = null
        when (val outcome = withContext(NonCancellable) { history.restore(offer.removal) }) {
            is Outcome.Success -> publish()
            is Outcome.Failure -> undoFailed(offer, outcome.error.message)
        }
    }

    // A failed undo keeps the offer unless a newer removal has replaced it.
    private fun undoFailed(
        offer: HeldRemoval,
        message: String,
    ) {
        if (model.held == null) model.held = offer
        tell(message, isError = true)
    }

    private fun forgetOffer(id: Long) {
        if (model.held?.offer?.id == id) changed { model.held = null }
    }

    // Publishing

    private fun request(destination: HistoryDestination) {
        model.navRequest = NavRequest(ids.next(), destination)
        publish()
    }

    private fun tell(
        text: String,
        isError: Boolean,
    ) {
        model.message = UserMessage(ids.next(), text, isError)
        publish()
    }

    private inline fun changed(change: () -> Unit) {
        change()
        publish()
    }

    /** Builds the state on the lane and sets it on the main dispatcher, in order (design section 4). */
    private fun publish() {
        val next = model.toState()
        viewModelScope.launch {
            mutableState.value = next
            if (next.phase != HistoryPhase.Loading) endFirstLoad()
        }
    }

    private fun endFirstLoad() {
        firstLoad?.end()
        firstLoad = null
    }

    private fun HistoryFilters.withSourceToggled(sourceId: String): HistoryFilters =
        copy(
            sourceIds =
                if (sourceId in
                    sourceIds
                ) {
                    sourceIds - sourceId
                } else {
                    sourceIds + sourceId
                },
        )
}
