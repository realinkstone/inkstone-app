package moe.boundless.feature.sources.home

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.SourceContentRating
import moe.boundless.data.sources.SavedRepoRepository
import moe.boundless.data.sources.install.LaunchReport
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.install.UpdateCheckOutcome
import moe.boundless.data.sources.install.UpdateSweepResult
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLaunchReports
import moe.boundless.data.testing.FakeSavedRepoRepository
import moe.boundless.data.testing.FakeSourceInstaller
import moe.boundless.data.testing.RecordingTracer
import moe.boundless.data.testing.testInstalled

/** An installed list store that also records the orders it was asked to apply, which the real store re-sorts and so hides. */
internal class RecordingInstalledRepository(
    val inner: FakeInstalledSourceRepository,
) : InstalledSourceRepository by inner {
    /** Each order passed to [setOrder], in order. */
    val orders: MutableList<List<String>> = mutableListOf()

    override suspend fun setOrder(orderedIds: List<String>) {
        orders += orderedIds
        inner.setOrder(orderedIds)
    }
}

/** A saved repository store whose save waits for [saveGate] once it is set. */
internal class GatedSavedRepos(
    private val inner: FakeSavedRepoRepository,
) : SavedRepoRepository by inner {
    var saveGate: CompletableDeferred<Unit>? = null

    /** How many saves started. */
    var saves: Int = 0
        private set

    override suspend fun save(repo: SavedRepo) {
        saves += 1
        saveGate?.await()
        inner.save(repo)
    }
}

/** An installer that notes each call that ran to its end, which a call cut short by a cancellation never does. */
internal class FinishLog(
    private val inner: SourceInstaller,
) : SourceInstaller by inner {
    /** `remove id`, `check id` and `sweep`, in the order they finished. */
    val finished: MutableList<String> = mutableListOf()

    override suspend fun remove(sourceId: String): Outcome<Unit> = inner.remove(sourceId).also { finished += "remove $sourceId" }

    override suspend fun checkForUpdate(source: InstalledSource): Outcome<UpdateCheckOutcome> =
        inner.checkForUpdate(source).also {
            finished +=
                "check ${source.id}"
        }

    override suspend fun checkForUpdates(): UpdateSweepResult = inner.checkForUpdates().also { finished += "sweep" }
}

/** The lanes of a test: the main and io ones are [main], the default one is its own so that work sent to it is visible. */
internal class TestLanes(
    main: CoroutineDispatcher,
    default: CoroutineDispatcher,
) : DispatcherProvider {
    override val io: CoroutineDispatcher = main
    override val default: CoroutineDispatcher = default
    override val main: CoroutineDispatcher = main
}

/** The Sources screen over fakes, made inside a [ViewModelStore] as the Apple holder does. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class HomeFixture(
    installed: List<InstalledSource>,
    saved: List<SavedRepo>,
    report: LaunchReport?,
    private val dispatcher: TestDispatcher,
) {
    /** The lane heavy work is meant for. Another dispatcher than the main one, so a test proves the work was sent there. */
    val defaultLane = CountingDispatcher(dispatcher.scheduler)

    val installedStore = RecordingInstalledRepository(FakeInstalledSourceRepository(installed))
    val repos = FakeSavedRepoRepository(saved)
    val gatedRepos = GatedSavedRepos(repos)
    val installer = FakeSourceInstaller(installedStore.inner)
    val finishLog = FinishLog(installer)
    val reports = FakeLaunchReports(report)
    val tracer = RecordingTracer()
    private val store = ViewModelStore()
    val viewModel: SourcesHomeViewModel =
        store.host {
            SourcesHomeViewModel(installedStore, gatedRepos, finishLog, reports, tracer, TestLanes(dispatcher, defaultLane))
        }

    val state: SourcesHomeUiState get() = viewModel.state.value

    /** Runs everything that is ready, then the work it started, until nothing is left. */
    fun settle() = dispatcher.scheduler.advanceUntilIdle()

    /** Sends [event] as the view would and lets the screen react. */
    fun send(event: SourcesHomeEvent) {
        viewModel.onEvent(event)
        settle()
    }

    /** Leaves the screen: ends the state holder's life as `ScreenHolder.close` does. */
    fun leave() = store.clear()

    /** The ids of the installed sources the screen lists, in order. */
    val listedIds: List<String> get() = state.installed.map { it.id }

    /** The ids of the installed sources the store holds, in its order. */
    suspend fun storedIds(): List<String> = installedStore.installed.first().map { it.id }
}

/** The three sources of the Dart layout test: the second is pinned, so it lists first. */
internal fun layoutSources(): List<InstalledSource> =
    listOf(
        testInstalled(id = "inst-one", name = "Installed One").copy(language = "en"),
        testInstalled(id = "inst-two", name = "Installed Two", pinned = true).copy(language = "en"),
        testInstalled(id = "inst-three", name = "Installed Three").copy(language = "en"),
    )

/** An installed source that only needs an id and a name. */
internal fun source(
    id: String,
    pinned: Boolean = false,
    rating: SourceContentRating = SourceContentRating.Safe,
) = testInstalled(id = id, name = id.replaceFirstChar { it.uppercase() }, pinned = pinned, rating = rating)

/** Runs [block] on a screen that has read its stores, unless [settle] is false. */
internal fun runHomeTest(
    installed: List<InstalledSource> = emptyList(),
    saved: List<SavedRepo> = emptyList(),
    report: LaunchReport? = null,
    settle: Boolean = true,
    block: suspend HomeFixture.() -> Unit,
) = runScreenTest { dispatcher ->
    val fixture = HomeFixture(installed, saved, report, dispatcher)
    try {
        if (settle) fixture.settle()
        fixture.block()
    } finally {
        fixture.leave()
    }
}
