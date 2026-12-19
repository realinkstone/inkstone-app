package moe.boundless.feature.search

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.SearchHandoff
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.CoverMarks
import moe.boundless.core.model.search.SearchMatchScope
import moe.boundless.core.model.search.SearchSettings
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.preferences.SearchHistory
import moe.boundless.core.preferences.SearchPreferences
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.content.CoverMarkFeed
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.sources.catalog.CatalogStore
import moe.boundless.data.sources.http.RateLaneStatuses
import moe.boundless.data.sources.http.ResponseCacheInvalidator
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.search.fanout.LibrarySuggester
import moe.boundless.feature.search.fanout.RunKind
import moe.boundless.feature.search.fanout.SearchFanOut
import moe.boundless.feature.search.fanout.SearchGate
import moe.boundless.feature.search.fanout.SearchInputs
import moe.boundless.feature.search.fanout.SearchNames
import moe.boundless.feature.search.fanout.SearchResults
import moe.boundless.feature.search.fanout.SearchRun
import moe.boundless.feature.search.fanout.SourceAnswer
import moe.boundless.feature.search.fanout.changesWhatIsAsked
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

/** How long the reader must stop typing before a search starts. */
internal val QUERY_DEBOUNCE = 400.milliseconds

private const val SAVE_FAILED = "Could not save that change."

/**
 * State holder of the Search tab (design section 5.6): one query asked of the installed sources, results per source, the options,
 * the recent searches and the saved titles that match.
 *
 * Every change to the screen runs on one lane of the default dispatcher, one step at a time: the events of the reader, the stores
 * and the answers of the sources, so nothing here needs a lock. The fan out starts on that lane and a source's call suspends off
 * it. A newer search, a refresh or leaving the screen cancels the run, and the answer of an older run is dropped. The state is
 * built on the lane and set on the main dispatcher.
 */
public class SearchViewModel internal constructor(
    runtime: SourceRuntime,
    lanes: RateLaneStatuses,
    installed: InstalledSourceRepository,
    content: ContentAccess,
    libraryContent: LibraryContentPreferences,
    markFeed: CoverMarkFeed,
    private val preferences: SearchPreferences,
    private val history: SearchHistory,
    libraryPages: LibraryPages,
    private val incognito: IncognitoSession,
    private val responseCache: ResponseCacheInvalidator,
    private val tracer: Tracer,
    clock: Clock,
    dispatchers: DispatcherProvider,
    private val handoff: SearchHandoff = SearchHandoff(),
    catalog: CatalogStore? = null,
    private val names: SearchNames? = null,
) : ScreenViewModel<SearchUiState, SearchEvent>() {
    private val mutableState = MutableStateFlow(SearchUiState())
    override val state: StateFlow<SearchUiState> = mutableState.asStateFlow()

    private val lane = dispatchers.default.limitedParallelism(1)
    private val ids = IdSequence()
    private val fanOut = SearchFanOut(runtime, lanes, clock, catalog = catalog)
    private val suggester = LibrarySuggester(libraryPages)

    // Everything below belongs to the lane.
    private val results = SearchResults()
    private val inputs = SearchInputs()
    private var query = ""
    private var asked = 0
    private var libraryGate: SearchGate? = null
    private var suggestions: List<LibrarySuggestion> = emptyList()
    private var message: UserMessage? = null
    private var navRequest: NavRequest<SearchDestination>? = null
    private var marks = CoverMarks()
    private var generation = 0
    private var runJob: Job? = null
    private var debounceJob: Job? = null
    private var suggestionJob: Job? = null
    private var waiting: SearchRun? = null

    init {
        viewModelScope.launch(lane) {
            installed.installed.collect {
                // Local Files is not searched: it has no catalog.
                inputs.sources = it.filter { source -> source.browsable }
                inputsChanged()
            }
        }
        viewModelScope.launch(lane) {
            content.rules.distinctUntilChanged().collect {
                inputs.rules = it
                inputsChanged()
            }
        }
        viewModelScope.launch(lane) {
            libraryContent.actions.distinctUntilChanged().collect {
                inputs.libraryActions = it
                inputsChanged()
            }
        }
        viewModelScope.launch(lane) {
            markFeed.marks(installed.installed).distinctUntilChanged().collect {
                marks = it
                publish()
            }
        }
        viewModelScope.launch(lane) {
            handoff.pending.collect { waiting -> if (waiting != null) handoff.take()?.let(::searchAsked) }
        }
        viewModelScope.launch(lane) { preferences.settings.distinctUntilChanged().collect(::settingsChanged) }
        viewModelScope.launch(lane) {
            history.recent.collect {
                inputs.recent = it
                inputs.deriveOptions()
                publish()
            }
        }
    }

    override fun onEvent(event: SearchEvent) {
        viewModelScope.launch(lane) { handle(event) }
    }

    private suspend fun handle(event: SearchEvent) {
        when (event) {
            is SearchEvent.QueryChanged -> queryChanged(event.text)
            is SearchEvent.Submit -> submit(event.text)
            is SearchEvent.RemoveRecent -> write { history.remove(event.query) }
            SearchEvent.ClearRecent -> write { history.clear() }
            SearchEvent.Refresh -> refresh()
            is SearchEvent.SetMatchScope -> write { preferences.update { it.copy(matchScope = event.scope) } }
            is SearchEvent.SetContentKind -> write { preferences.update { it.copy(contentKind = event.kind) } }
            is SearchEvent.SetSaveHistory -> write { preferences.update { it.copy(saveHistory = event.enabled) } }
            is SearchEvent.SetHideEmptySources -> write { preferences.update { it.copy(hideEmptySources = event.enabled) } }
            is SearchEvent.SetAlternateNames -> write { preferences.update { it.copy(alternateNames = event.enabled) } }
            is SearchEvent.SetSourceExcluded -> write { preferences.update { it.withExcluded(event.sourceId, event.excluded) } }
            is SearchEvent.RevealCover -> if (results.reveal(event.sourceId, event.mangaId)) publish()
            is SearchEvent.OpenTitle -> openTitle(event.sourceId, event.mangaId)
            is SearchEvent.OpenSuggestion -> request(SearchDestination.OpenSeries(event.series))
            is SearchEvent.OpenSource -> openSource(event.sourceId)
            SearchEvent.OpenSources -> request(SearchDestination.OpenSources)
            is SearchEvent.MessageShown -> if (message?.id == event.id) changed { message = null }
            is SearchEvent.NavHandled -> if (navRequest?.id == event.id) changed { navRequest = null }
        }
    }

    // What the stores tell

    private fun inputsChanged() {
        inputs.browseGate()?.let(results::regate)
        val nextLibraryGate = inputs.libraryGate()
        val libraryChanged = nextLibraryGate != null && !nextLibraryGate.decidesLike(libraryGate)
        if (nextLibraryGate != null) libraryGate = nextLibraryGate
        inputs.derive()
        if (libraryChanged) suggest(query.trim())
        startWaiting()
        publish()
    }

    /** The saved options changed. A change to what is asked, or to how an answer is cut down, asks the search on screen again. */
    private fun settingsChanged(next: SearchSettings) {
        val before = inputs.settings
        inputs.settings = next
        inputs.derive()
        if (before != null && results.started && before.changesWhatIsAsked(next)) {
            startRun(SearchRun(results.query, RunKind.Repeat))
        } else {
            startWaiting()
            publish()
        }
    }

    // Typing and searching

    private fun queryChanged(text: String) {
        if (text == query) return
        query = text
        debounceJob?.cancel()
        debounceJob = null
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            waiting = null
            stopRun()
            results.clear()
        } else {
            debounceJob =
                viewModelScope.launch(lane) {
                    delay(QUERY_DEBOUNCE)
                    startRun(SearchRun(trimmed, RunKind.Typed))
                }
        }
        suggest(trimmed)
        publish()
    }

    private fun submit(text: String) {
        query = text
        debounceJob?.cancel()
        debounceJob = null
        val trimmed = text.trim()
        suggest(trimmed)
        if (trimmed.isEmpty()) {
            publish()
        } else {
            startRun(SearchRun(trimmed, RunKind.Submitted))
        }
    }

    /** Another page left [text] to search: the field shows it and it is searched at once. */
    private fun searchAsked(text: String) {
        asked += 1
        submit(text)
    }

    private fun refresh() {
        if (!results.started || results.query.isEmpty()) return
        responseCache.invalidateAll()
        startRun(SearchRun(results.query, RunKind.Repeat))
    }

    /** Starts [run] now, or when the stores have answered if they have not. It replaces the run in flight. */
    private fun startRun(run: SearchRun) {
        if (!inputs.ready) {
            waiting = run
            return
        }
        waiting = null
        stopRun()
        val mine = generation
        val asked = inputs.askable
        results.begin(run.text, asked)
        if (run.kind == RunKind.Submitted) saveQuery(run.text, typing = false)
        publish()
        val span = tracer.begin(TraceNames.SCREEN_SEARCH)
        val job =
            viewModelScope.launch(lane) {
                coroutineScope {
                    launch { fanOut.run(asked, run.text) { answer -> deliver(mine, run, answer) } }
                    launch { alsoAskOtherNames(mine, run, asked) }
                }
                if (mine == generation) finished(run)
            }
        job.invokeOnCompletion { span.end() }
        runJob = job
    }

    /**
     * Looks up the other names of the work the search names (the romaji, the English title) and asks the sources for those too, so a
     * source that lists the title under another name shows up. It runs beside the search for the typed name, which is never
     * held back; what it finds is added to each source's block as it lands.
     */
    private suspend fun alsoAskOtherNames(
        mine: Int,
        run: SearchRun,
        asked: List<moe.boundless.core.model.InstalledSource>,
    ) {
        val settings = inputs.settings ?: return
        val lookup = names ?: return
        if (!settings.alternateNames) return
        val others = lookup.alternatesOf(run.text, settings.contentKind)
        if (others.isEmpty() || mine != generation) return
        results.alsoAsking(others)
        publish()
        for (other in others) {
            fanOut.run(asked, other) { answer ->
                if (mine == generation && answer is SourceAnswer.Results) {
                    results.alsoAnswered(answer.source, answer.titles, other, settings.matchScope)
                    publish()
                }
            }
        }
    }

    private fun startWaiting() {
        val run = waiting ?: return
        if (inputs.ready) startRun(run)
    }

    /** Cancels the run in flight. An answer that still arrives belongs to an older generation and is dropped. */
    private fun stopRun() {
        runJob?.cancel()
        runJob = null
        generation += 1
    }

    private fun deliver(
        mine: Int,
        run: SearchRun,
        answer: SourceAnswer,
    ) {
        if (mine != generation) return
        val scope = inputs.settings?.matchScope ?: SearchMatchScope.All
        when (answer) {
            is SourceAnswer.Results -> results.answered(answer.source, answer.titles, run.text, scope)
            is SourceAnswer.Failure -> results.failed(answer.source, answer.message)
        }
        publish()
    }

    /** Every source has answered. A search the debounce started is kept in the recent searches only if it found something. */
    private fun finished(run: SearchRun) {
        if (run.kind == RunKind.Typed && results.foundSomething) saveQuery(run.text, typing = true)
    }

    // Recent searches

    private fun saveQuery(
        text: String,
        typing: Boolean,
    ) {
        if (incognito.active.value || inputs.settings?.saveHistory == false) return
        viewModelScope.launch(lane) { write { history.remember(text, typing) } }
    }

    // The saved titles that match

    private fun suggest(text: String) {
        suggestionJob?.cancel()
        suggestionJob = null
        if (text.isEmpty()) {
            suggestions = emptyList()
            return
        }
        val gate = libraryGate ?: return
        suggestionJob =
            viewModelScope.launch(lane) {
                val next = suggester.suggest(text, gate)
                if (next != suggestions) changed { suggestions = next }
            }
    }

    // Opening

    private fun openTitle(
        sourceId: String,
        mangaId: String,
    ) {
        val card = results.cardOf(sourceId, mangaId) ?: return
        if (!card.coverBlurred) request(SearchDestination.OpenSeries(SeriesRef(sourceId, mangaId)))
    }

    private fun openSource(sourceId: String) {
        if (inputs.sources?.any { it.id == sourceId } == true) request(SearchDestination.OpenSource(sourceId))
    }

    // Publishing

    /** A write to a store finishes even when the screen goes away. A refused one is told to the reader. */
    private suspend fun write(change: suspend () -> Unit) {
        try {
            withContext(NonCancellable) { change() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            changed { message = UserMessage(ids.next(), SAVE_FAILED, isError = true) }
        }
    }

    private fun request(destination: SearchDestination) {
        changed { navRequest = NavRequest(ids.next(), destination) }
    }

    private inline fun changed(change: () -> Unit) {
        change()
        publish()
    }

    /** Builds the state on the lane and sets it on the main dispatcher, in order (design section 4). */
    private fun publish() {
        val live = inputs.askableIds
        val sections = results.sections(live, inputs.settings?.hideEmptySources ?: true)
        val pending = results.pendingNames(live)
        val failures = results.failures(live)
        val phase =
            when {
                !results.started -> SearchPhase.Idle
                pending.isNotEmpty() -> SearchPhase.Searching
                else -> SearchPhase.Done
            }
        val next =
            SearchUiState(
                query = query,
                asked = asked,
                searchedQuery = results.query,
                phase = phase,
                sections = sections,
                pendingSourceNames = pending,
                askedSources = live.size,
                failures = failures,
                emptyReason = inputs.emptyReason(phase, sections.isEmpty(), failures.isNotEmpty()),
                recent = inputs.recent,
                librarySuggestions = suggestions,
                options = inputs.options,
                message = message,
                navRequest = navRequest,
                marks = marks,
                alsoSearchedAs = results.alsoSearched,
            )
        viewModelScope.launch { mutableState.value = next }
    }
}
