package moe.boundless.feature.settings

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.model.ContentSettings
import moe.boundless.data.testing.FakeAccountGate
import moe.boundless.data.testing.FakeAppPreferences
import moe.boundless.data.testing.FakeContentPreferences
import moe.boundless.data.testing.FakeSourceSessions
import moe.boundless.data.testing.RecordingTracer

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

/** The Settings screen over fakes, made inside a [ViewModelStore] as the Apple holder does, so [leave] ends its life as leaving does. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SettingsFixture(
    private val dispatcher: TestDispatcher,
    content: ContentSettings,
    signedIn: Boolean,
    autoUpdate: Boolean,
) {
    val content = FakeContentPreferences(content)
    val account = FakeAccountGate(signedIn)
    val app = FakeAppPreferences(autoUpdate = autoUpdate)
    val sessions = FakeSourceSessions()
    val tracer = RecordingTracer()
    private val store = ViewModelStore()

    val viewModel: SettingsViewModel by lazy {
        val factory =
            viewModelFactory {
                addInitializer(SettingsViewModel::class) { SettingsViewModel(this@SettingsFixture.content, account, app, sessions, tracer) }
            }
        ViewModelProvider.create(store, factory)[SettingsViewModel::class]
    }

    val state: SettingsUiState get() = viewModel.state.value

    /** Opens the screen: makes the holder, which starts reading its stores. */
    fun open(): SettingsViewModel = viewModel

    /** Runs everything that is ready, then the work it started, until nothing is left. */
    fun settle() = dispatcher.scheduler.advanceUntilIdle()

    /** Sends [event] as the view would and lets the screen react. */
    fun send(event: SettingsEvent) {
        viewModel.onEvent(event)
        settle()
    }

    /** Leaves the screen: ends the state holder's life as `ScreenHolder.close` does. */
    fun leave() = store.clear()
}

/** Runs [block] on a Settings screen that has read its stores, unless [settle] is false. */
internal fun runSettingsTest(
    content: ContentSettings = ContentSettings(),
    signedIn: Boolean = false,
    autoUpdate: Boolean = true,
    settle: Boolean = true,
    block: suspend SettingsFixture.() -> Unit,
) = runSettingsScreenTest { dispatcher ->
    val fixture = SettingsFixture(dispatcher, content, signedIn, autoUpdate)
    try {
        fixture.open()
        if (settle) fixture.settle()
        fixture.block()
    } finally {
        fixture.leave()
    }
}
