package moe.boundless.feature.sources.settings

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SettingsField
import moe.boundless.core.webview.NoWebViewHost
import moe.boundless.core.webview.WebViewHost
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeSourceInstaller
import moe.boundless.data.testing.FakeSourceSessions
import moe.boundless.data.testing.FakeSourceSettingsRepository
import moe.boundless.data.testing.RecordingTracer
import moe.boundless.data.testing.testInstalled
import kotlin.coroutines.CoroutineContext

/** The source id every settings test uses. */
internal const val SOURCE_ID = "ext"

/** The website of a source that has an account row. */
internal const val SITE = "https://site.example"

/** A web view host that is not [NoWebViewHost], so the registry reports that a login can be offered. */
internal val realWebViewHost: WebViewHost = object : WebViewHost by NoWebViewHost {}

/** A test dispatcher that counts what it was asked to run, to prove that work went to the lane it was meant for. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class CountingLane(
    scheduler: TestCoroutineScheduler,
) : CoroutineDispatcher() {
    private val delegate = StandardTestDispatcher(scheduler)

    /** How many blocks were dispatched so far. */
    var dispatched: Int = 0
        private set

    override fun dispatch(
        context: CoroutineContext,
        block: Runnable,
    ) {
        dispatched += 1
        delegate.dispatch(context, block)
    }
}

/** The lanes of a test: main and io are one dispatcher, the default lane is its own so work sent to it can be counted. */
internal class SettingsLanes(
    override val main: CoroutineDispatcher,
    override val default: CoroutineDispatcher,
) : DispatcherProvider {
    override val io: CoroutineDispatcher = main
}

/**
 * Runs [block] with a test dispatcher as the main one, which the scope of every state holder uses, and puts the main
 * dispatcher back afterwards. The block runs on the same test scheduler, so it can advance the holder's work.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun runSettingsScreenTest(block: suspend TestScope.(TestDispatcher) -> Unit) {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
        runTest(dispatcher) { block(dispatcher) }
    } finally {
        Dispatchers.resetMain()
    }
}

/**
 * A source's settings screen over fakes, made inside a [ViewModelStore] as the Apple holder does, so [leave] ends its life
 * exactly as leaving the screen does. The installer writes through to [settings], as the real one does.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SourceSettingsFixture(
    private val scope: TestScope,
    private val dispatcher: TestDispatcher,
    sources: List<InstalledSource>,
) {
    val installed = FakeInstalledSourceRepository(sources)
    val settings = FakeSourceSettingsRepository()
    val installer = FakeSourceInstaller(installed, settings)
    val sessions = FakeSourceSessions()
    val webViews = WebViewHostRegistry()
    val tracer = RecordingTracer()

    /** The lane heavy work is meant for, another dispatcher than the main one. */
    val defaultLane = CountingLane(dispatcher.scheduler)

    /** Every state the screen published, in order, from the moment [recordStates] was called. */
    val seen: MutableList<SourceSettingsUiState> = mutableListOf()

    private val store = ViewModelStore()

    /** The holder, made on first use so a test can store values before the screen opens. */
    val viewModel: SourceSettingsViewModel by lazy {
        val factory =
            viewModelFactory {
                addInitializer(SourceSettingsViewModel::class) {
                    SourceSettingsViewModel(
                        SOURCE_ID,
                        installed,
                        settings,
                        installer,
                        sessions,
                        webViews,
                        tracer,
                        SettingsLanes(dispatcher, defaultLane),
                    )
                }
            }
        ViewModelProvider.create(store, factory)[SourceSettingsViewModel::class]
    }

    val state: SourceSettingsUiState get() = viewModel.state.value

    /** Opens the screen: makes the holder, which starts reading its stores. */
    fun open(): SourceSettingsViewModel = viewModel

    /** Collects every state the holder publishes into [seen], without waiting for the dispatcher. */
    fun recordStates() {
        scope.backgroundScope.launch(UnconfinedTestDispatcher(dispatcher.scheduler)) { viewModel.state.collect { seen += it } }
    }

    /** Runs everything that is ready, then the work it started, until nothing is left. */
    fun settle() = dispatcher.scheduler.advanceUntilIdle()

    /** Sends [event] as the view would and lets the screen react. */
    fun send(event: SourceSettingsEvent) {
        viewModel.onEvent(event)
        settle()
    }

    /** Leaves the screen: ends the state holder's life as `ScreenHolder.close` does. */
    fun leave() = store.clear()

    /** The text field with [key] as the screen shows it. */
    fun text(key: String): SettingsFieldUi.Text = field(key) as SettingsFieldUi.Text

    /** The field with [key], wherever it sits. */
    fun field(key: String): SettingsFieldUi = state.groups.flatMap { it.fields }.first { it.key == key }

    /** The text stored for [key] now, or null when there is no row. */
    suspend fun stored(key: String): String? = settings.get(SOURCE_ID, key)
}

/** An installed source with the schema and website a test names. */
internal fun settingsSource(
    schema: List<SettingsField> = emptyList(),
    website: String? = null,
    hosts: List<String> = emptyList(),
): InstalledSource = testInstalled(id = SOURCE_ID, name = "Some Source", website = website, settingsSchema = schema, hosts = hosts)

/**
 * Runs [block] on a screen for [source] that has read its stores, unless [settle] is false. [values] are stored before the
 * screen opens, as an earlier visit would have left them; [source] null leaves nothing installed.
 */
internal fun runSourceSettingsTest(
    source: InstalledSource? = settingsSource(),
    values: Map<String, String> = emptyMap(),
    settle: Boolean = true,
    block: suspend SourceSettingsFixture.() -> Unit,
) = runSettingsScreenTest { dispatcher ->
    val fixture = SourceSettingsFixture(this, dispatcher, listOfNotNull(source))
    try {
        values.forEach { (key, value) -> fixture.settings.set(SOURCE_ID, key, value) }
        fixture.open()
        if (settle) fixture.settle()
        fixture.block()
    } finally {
        fixture.leave()
    }
}
