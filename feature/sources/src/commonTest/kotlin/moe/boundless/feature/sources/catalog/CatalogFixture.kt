package moe.boundless.feature.sources.catalog

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.withContext
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.SourceListing
import moe.boundless.data.sources.SourceCatalogRepository
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeSavedRepoRepository
import moe.boundless.data.testing.FakeSourceCatalogRepository
import moe.boundless.data.testing.FakeSourceInstaller
import moe.boundless.data.testing.RecordingTracer
import moe.boundless.feature.sources.home.CountingDispatcher
import moe.boundless.feature.sources.home.TestLanes
import moe.boundless.feature.sources.home.host
import moe.boundless.feature.sources.home.runScreenTest

internal const val REPO = "https://example.com/repo"

/** The rules of a reader who is signed in, has unlocked restricted content and chose to see restricted sources. */
internal fun unlockedRules(): ContentRules =
    ContentRules(ContentSettings(showAdultSources = true, unrestrictedUnlocked = true), signedIn = true)

/**
 * A catalog that answers each request with an answer the test completes by hand. It waits for the answer where nothing can
 * cancel it, like a parser that does not look for cancellation, so a test proves that an answer nobody wants is dropped by
 * the state holder and not merely by its job being cancelled.
 */
internal class ScriptedCatalog : SourceCatalogRepository {
    /** One answer per request, in the order the requests came. */
    val answers: MutableList<CompletableDeferred<Outcome<List<SourceListing>>>> = mutableListOf()

    override suspend fun fetchSources(repoUrl: String): Outcome<List<SourceListing>> {
        val answer = CompletableDeferred<Outcome<List<SourceListing>>>()
        answers += answer
        return withContext(NonCancellable) { answer.await() }
    }
}

/** The repository catalog over fakes, made inside a [ViewModelStore] as the Apple holder does. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class CatalogFixture(
    repoUrl: String,
    installed: List<InstalledSource>,
    saved: List<SavedRepo>,
    rules: ContentRules,
    manifest: Outcome<List<SourceListing>>,
    catalog: SourceCatalogRepository?,
    private val dispatcher: TestDispatcher,
) {
    val fakeCatalog = FakeSourceCatalogRepository().also { it.listings[repoUrl] = manifest }
    val installedStore = FakeInstalledSourceRepository(installed)
    val repos = FakeSavedRepoRepository(saved)
    val installer = FakeSourceInstaller(installedStore)
    val content = FakeContentAccess(rules)
    val tracer = RecordingTracer()

    /** The lane heavy work is meant for. Another dispatcher than the main one, so a test proves the work was sent there. */
    val defaultLane = CountingDispatcher(dispatcher.scheduler)
    private val store = ViewModelStore()
    val viewModel: RepoCatalogViewModel =
        store.host {
            RepoCatalogViewModel(
                repoUrl,
                catalog ?: fakeCatalog,
                repos,
                installedStore,
                installer,
                content,
                tracer,
                TestLanes(dispatcher, defaultLane),
            )
        }

    val state: RepoCatalogUiState get() = viewModel.state.value

    /** The ids of the rows the catalog lists, in order. */
    val rowIds: List<String> get() = state.rows.map { it.id }

    /** The row for [id]. */
    fun row(id: String): ListingRow = state.rows.first { it.id == id }

    /** Runs everything that is ready, then the work it started, until nothing is left. */
    fun settle() = dispatcher.scheduler.advanceUntilIdle()

    /** Sends [event] as the view would and lets the screen react. */
    fun send(event: RepoCatalogEvent) {
        viewModel.onEvent(event)
        settle()
    }

    /** Leaves the screen: ends the state holder's life as `ScreenHolder.close` does. */
    fun leave() = store.clear()
}

/**
 * Runs [block] on a catalog that has fetched [manifest], unless [settle] is false. A [catalog] replaces the fake that serves
 * [manifest].
 */
internal fun runCatalogTest(
    manifest: Outcome<List<SourceListing>> = Outcome.Success(emptyList()),
    installed: List<InstalledSource> = emptyList(),
    saved: List<SavedRepo> = emptyList(),
    rules: ContentRules = ContentRules(),
    catalog: SourceCatalogRepository? = null,
    settle: Boolean = true,
    block: suspend CatalogFixture.() -> Unit,
) = runScreenTest { dispatcher ->
    val fixture = CatalogFixture(REPO, installed, saved, rules, manifest, catalog, dispatcher)
    try {
        if (settle) fixture.settle()
        fixture.block()
    } finally {
        fixture.leave()
    }
}

/** A manifest that lists these sources. */
internal fun manifestOf(vararg listings: SourceListing): Outcome<List<SourceListing>> = Outcome.Success(listings.toList())
