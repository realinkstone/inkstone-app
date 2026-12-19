package moe.boundless.feature.settings.appearance

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.OnboardingStatus
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.data.testing.FakeAppearancePreferences
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.feature.settings.runSettingsScreenTest

/** A seed for the Wallpaper accent: a saturated blue. */
internal const val SEED: Int = 0xFF3F6FE0.toInt()

/** A second seed, so a change of the OS color can be told from the first. */
internal const val OTHER_SEED: Int = 0xFFE0643F.toInt()

/** An [AppearancePreferences] over the fake that counts the writes and can be made to fail them. */
internal class RecordingAppearancePreferences(
    private val inner: FakeAppearancePreferences,
) : AppearancePreferences {
    override val settings: Flow<AppearanceSettings> = inner.settings

    /** Whether a write fails the way a full disk does. */
    var failing: Boolean = false

    /** How many times [update] was asked, failed asks excluded. */
    var updates: Int = 0
        private set

    /** The platform of every first run asked for. */
    val firstRuns: MutableList<LookPlatform> = mutableListOf()

    /** The settings now. */
    val current: AppearanceSettings get() = inner.current

    /** Whether a document is stored. */
    val stored: Boolean get() = inner.stored

    override suspend fun update(change: (AppearanceSettings) -> AppearanceSettings) {
        check(!failing) { "disk full" }
        updates += 1
        inner.update(change)
    }

    override suspend fun ensureFirstRun(platform: LookPlatform) {
        check(!failing) { "disk full" }
        firstRuns += platform
        inner.ensureFirstRun(platform)
    }

    override val onboarding: Flow<OnboardingStatus> = inner.onboarding

    override suspend fun completeOnboarding() {
        check(!failing) { "disk full" }
        inner.completeOnboarding()
    }
}

/** An [ErrorLog] that keeps what it is told. */
internal class RecordingErrorLog : ErrorLog {
    val records: MutableList<String> = mutableListOf()

    override fun record(
        message: String,
        level: LogLevel,
        source: String?,
    ) {
        records += message
    }
}

/** The appearance feature over fakes: the store, the hub, the service and a page made inside a [ViewModelStore] like the app does. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class AppearanceFixture(
    private val dispatcher: TestDispatcher,
    initial: AppearanceSettings,
    stored: Boolean,
    environment: LookEnvironment,
) {
    val preferences = RecordingAppearancePreferences(FakeAppearancePreferences(initial, stored))
    val hub = LookEnvironmentHub(environment)
    val errors = RecordingErrorLog()
    val service = LookService(preferences, hub, TestDispatcherProvider(dispatcher), errors)
    private val store = ViewModelStore()

    val viewModel: AppearanceViewModel by lazy {
        val factory =
            viewModelFactory {
                addInitializer(AppearanceViewModel::class) { AppearanceViewModel(preferences, service, hub) }
            }
        ViewModelProvider.create(store, factory)[AppearanceViewModel::class]
    }

    val state: AppearanceUiState get() = viewModel.state.value

    val look: ResolvedLook get() = service.look.value

    /** Runs everything that is ready, then the work it started, until nothing is left. */
    fun settle() = dispatcher.scheduler.advanceUntilIdle()

    /** Starts the service on [platform] and lets it read the store. */
    fun start(platform: LookPlatform) {
        service.start(platform)
        settle()
    }

    /** Feeds the hub as a platform would and lets the look follow. */
    fun feed(environment: LookEnvironment) {
        hub.update(environment)
        settle()
    }

    /** Changes the stored settings from outside the page, as a restore or another screen would. */
    suspend fun change(transform: (AppearanceSettings) -> AppearanceSettings) {
        preferences.update(transform)
        settle()
    }

    /** Sends [event] as the page would and lets the screen react. */
    fun send(event: AppearanceEvent) {
        viewModel.onEvent(event)
        settle()
    }

    /** Ends the page's life as leaving it does. */
    fun leave() = store.clear()
}

/** Runs [block] on the appearance feature over fakes. The service is started on [platform] and the page opened, unless [start] is false. */
internal fun runAppearanceTest(
    platform: LookPlatform = LookPlatform.Android,
    initial: AppearanceSettings = AppearanceSettings(),
    stored: Boolean = true,
    environment: LookEnvironment = LookEnvironment(platform = platform),
    start: Boolean = true,
    block: suspend AppearanceFixture.() -> Unit,
) = runSettingsScreenTest { dispatcher ->
    val fixture = AppearanceFixture(dispatcher, initial, stored, environment)
    try {
        if (start) {
            fixture.start(platform)
            fixture.viewModel
            fixture.settle()
        }
        fixture.block()
    } finally {
        fixture.leave()
    }
}
