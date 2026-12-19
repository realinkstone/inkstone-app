package moe.boundless.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.SearchHandoff
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.search.SearchSettings
import moe.boundless.core.preferences.SearchPreferences
import moe.boundless.core.testing.FakeClock
import moe.boundless.data.content.CoverMarkFeed
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeIncognitoSession
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryContentPreferences
import moe.boundless.data.testing.FakeLibraryPreferences
import moe.boundless.data.testing.FakeRateLaneStatuses
import moe.boundless.data.testing.FakeResponseCacheInvalidator
import moe.boundless.data.testing.FakeSearchHistory
import moe.boundless.data.testing.FakeSearchPreferences
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.RecordingTracer
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.feature.search.fanout.SearchNames
import kotlin.time.Duration

/** Makes a state holder the way the Apple `ScreenHolder` does, so a test can end its life with [ViewModelStore.clear]. */
internal inline fun <reified VM : ViewModel> ViewModelStore.host(noinline create: () -> VM): VM {
    val factory = viewModelFactory { addInitializer(VM::class) { create() } }
    return ViewModelProvider.create(this, factory)[VM::class]
}

/** Runs [block] with a test dispatcher as the main one, which the scope of every state holder uses. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun runSearchTest(block: suspend TestScope.(TestDispatcher) -> Unit) {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
        runTest(dispatcher) { block(dispatcher) }
    } finally {
        Dispatchers.resetMain()
    }
}

/** A [SearchPreferences] that refuses its writes on demand, as a full disk does, and can answer its first read late. */
internal class SwitchablePreferences(
    val inner: FakeSearchPreferences,
    private val readGate: CompletableDeferred<Unit>? = null,
) : SearchPreferences {
    /** While true every write throws. */
    var refuse: Boolean = false

    override val settings: Flow<SearchSettings> =
        flow {
            readGate?.await()
            emitAll(inner.settings)
        }

    override suspend fun update(change: (SearchSettings) -> SearchSettings) {
        check(!refuse) { "The settings file is full." }
        inner.update(change)
    }
}

/** A source with a name that is easy to read in a failing assertion. */
internal fun source(
    id: String,
    name: String = "Source ${id.uppercase()}",
    medium: SourceMedium = SourceMedium.Comics,
    enabled: Boolean = true,
): InstalledSource = testInstalled(id = id, name = name, medium = medium, enabled = enabled)

/** A result with the fields a search looks at. */
internal fun manga(
    id: String,
    title: String = "Title $id",
    author: String? = null,
    tags: List<String> = emptyList(),
    rating: ContentRating? = null,
): SourceManga = testManga(mangaId = id, title = title, author = author, tags = tags, contentRating = rating)

/**
 * The Search tab over fakes, made inside a [ViewModelStore] as the Apple holder does. The default sources are `a`, `b` and `c`.
 * Every source has a client that answers nothing until a test says what it finds with [answer].
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SearchFixture(
    private val scope: TestScope,
    private val dispatcher: TestDispatcher,
    sources: List<InstalledSource>,
    rules: ContentRules,
    settings: SearchSettings,
    recent: List<String>,
    libraryActions: LibraryContentSettings,
    settingsGate: CompletableDeferred<Unit>? = null,
    names: SearchNames? = null,
) {
    val runtime = FakeSourceRuntime()
    val lanes = FakeRateLaneStatuses()
    val installed = FakeInstalledSourceRepository(sources)
    val content = FakeContentAccess(rules)
    val libraryContent = FakeLibraryContentPreferences(libraryActions)
    val prefs = FakeSearchPreferences(settings)
    val preferences = SwitchablePreferences(prefs, settingsGate)
    val history = FakeSearchHistory(recent)
    val library = FakeLibrary()
    val libraryPreferences = FakeLibraryPreferences()
    val markFeed = CoverMarkFeed(libraryPreferences, libraryContent, content, library)
    val incognito = FakeIncognitoSession()
    val cache = FakeResponseCacheInvalidator()
    val tracer = RecordingTracer()
    val clock = FakeClock()
    val handoff = SearchHandoff()
    val clients: MutableMap<String, FakeSourceClient> = mutableMapOf()
    private val store = ViewModelStore()

    init {
        sources.forEach(::register)
    }

    val vm: SearchViewModel =
        store.host {
            SearchViewModel(
                runtime = runtime,
                lanes = lanes,
                installed = installed,
                content = content,
                libraryContent = libraryContent,
                markFeed = markFeed,
                preferences = preferences,
                history = history,
                libraryPages = library,
                incognito = incognito,
                responseCache = cache,
                tracer = tracer,
                clock = clock,
                dispatchers = TestDispatcherProvider(dispatcher),
                handoff = handoff,
                names = names,
            )
        }

    val state: SearchUiState get() = vm.state.value

    /** Gives [source] a client that answers nothing, and installs it if it is not yet. */
    fun register(source: InstalledSource): FakeSourceClient {
        val client = FakeSourceClient(sourceId = source.id)
        clients[source.id] = client
        runtime.clients[source.id] = client
        return client
    }

    /** Installs another source with a client. */
    fun install(source: InstalledSource): FakeSourceClient {
        installed.add(source)
        return register(source)
    }

    /** Runs everything that is ready, then the work it started, until nothing is left. Time passes as the work needs. */
    fun settle() = dispatcher.scheduler.advanceUntilIdle()

    /** Runs what is ready now and lets no time pass. */
    fun runNow() = dispatcher.scheduler.runCurrent()

    /** Lets [time] pass and runs what became ready, the work that sits exactly at its end included. */
    fun pass(time: Duration) {
        clock.advance(time)
        dispatcher.scheduler.advanceTimeBy(time)
        dispatcher.scheduler.runCurrent()
    }

    /** Sends [event] as the view would and lets the screen react. */
    fun send(event: SearchEvent) {
        vm.onEvent(event)
        settle()
    }

    /** Sends [event] and runs only what is ready, so a timer in the holder stays where it is. */
    fun sendNow(event: SearchEvent) {
        vm.onEvent(event)
        runNow()
    }

    /** Types [text] and lets the debounce pass, so the search runs. */
    fun type(text: String) = send(SearchEvent.QueryChanged(text))

    /** Submits [text] and lets the search run to its end. */
    fun submit(text: String) = send(SearchEvent.Submit(text))

    /** Makes source [id] find [titles], as it ranks them. */
    fun answer(
        id: String,
        vararg titles: SourceManga,
    ) {
        clients.getValue(id).searchHandler = { Outcome.Success(SourceSearchPage(titles.toList(), null)) }
    }

    /** Makes source [id] wait on the returned gate before it answers as it did. */
    fun hold(id: String): CompletableDeferred<Unit> {
        val gate = CompletableDeferred<Unit>()
        val client = clients.getValue(id)
        val answer = client.searchHandler
        client.searchHandler = { query ->
            gate.await()
            answer(query)
        }
        return gate
    }

    /** The texts the sources were asked for, per source id. */
    fun asked(id: String): List<String?> = clients.getValue(id).searches.map { it.title }

    /** The sources that were asked at least once, in the order of their first question. */
    fun askedSources(): List<String> = runtime.requested.distinct()

    /** The titles of the cards of the section of [id], in order. */
    fun cards(id: String): List<String> =
        state.sections
            .firstOrNull { it.sourceId == id }
            ?.results
            ?.map { it.title }
            .orEmpty()

    /** The ids of the sections, in order. */
    val sectionIds: List<String> get() = state.sections.map { it.sourceId }

    /** Every state the screen publishes from now on, one entry per change the view would see. */
    fun recordStates(): List<SearchUiState> {
        val seen = mutableListOf<SearchUiState>()
        scope.backgroundScope.launch(UnconfinedTestDispatcher(dispatcher.scheduler)) { vm.state.collect { seen += it } }
        return seen
    }

    /** Leaves the screen: ends the state holder's life as `ScreenHolder.close` does. */
    fun leave() = store.clear()
}

/** Runs [block] on a Search tab that has read its stores. */
internal fun runSearchTab(
    sources: List<InstalledSource> = listOf(source("a"), source("b"), source("c")),
    rules: ContentRules = ContentRules(),
    settings: SearchSettings = SearchSettings(),
    recent: List<String> = emptyList(),
    libraryActions: LibraryContentSettings = LibraryContentSettings(),
    names: SearchNames? = null,
    block: suspend SearchFixture.() -> Unit,
) = runSearchTest { dispatcher ->
    val fixture = SearchFixture(this, dispatcher, sources, rules, settings, recent, libraryActions, names = names)
    try {
        fixture.settle()
        fixture.block()
    } finally {
        fixture.leave()
    }
}
