package moe.boundless.integration

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.commonModule
import moe.boundless.core.database.createFileDriver
import moe.boundless.core.database.databaseModule
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.images.imagesModule
import moe.boundless.core.js.jsModule
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceListing
import moe.boundless.core.network.HttpFetcher
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.UserAgentQualifier
import moe.boundless.core.preferences.AppPreferences
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.core.preferences.ContentPreferences
import moe.boundless.core.preferences.HistoryPreferences
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.preferences.LibraryPreferences
import moe.boundless.core.preferences.LibraryUpdatePreferences
import moe.boundless.core.preferences.NavLayoutPreferences
import moe.boundless.core.preferences.SearchHistory
import moe.boundless.core.preferences.SearchPreferences
import moe.boundless.core.preferences.SidebarPreferences
import moe.boundless.core.preferences.backup.PreferenceBlobs
import moe.boundless.core.preferences.backup.RetainedBlobs
import moe.boundless.core.preferences.preferencesModule
import moe.boundless.core.security.SecretStore
import moe.boundless.core.security.securityModule
import moe.boundless.core.tracing.Tracer
import moe.boundless.core.tracing.tracingModule
import moe.boundless.core.webview.webViewHostModule
import moe.boundless.data.content.AccountGate
import moe.boundless.data.content.contentModule
import moe.boundless.data.library.CategoryRepository
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.data.library.LibraryUpdateStatusStore
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.library.ReadingRecorder
import moe.boundless.data.library.libraryModule
import moe.boundless.data.sources.SavedRepoRepository
import moe.boundless.data.sources.SourceCatalogRepository
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.sourcesDataModule
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.sources.state.SourceSettingsRepository
import moe.boundless.data.testing.FakeAccountGate
import moe.boundless.data.testing.perfBudgetScale
import moe.boundless.feature.browse.BrowseHomeEvent
import moe.boundless.feature.browse.BrowseHomeUiState
import moe.boundless.feature.browse.BrowseHomeViewModel
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.browse.SourceBrowseViewModel
import moe.boundless.feature.browse.browseFeatureModule
import moe.boundless.feature.history.HistoryEvent
import moe.boundless.feature.history.HistoryUiState
import moe.boundless.feature.history.HistoryViewModel
import moe.boundless.feature.history.historyFeatureModule
import moe.boundless.feature.library.CategoriesEvent
import moe.boundless.feature.library.CategoriesUiState
import moe.boundless.feature.library.CategoriesViewModel
import moe.boundless.feature.library.CategoryAssignEvent
import moe.boundless.feature.library.CategoryAssignUiState
import moe.boundless.feature.library.CategoryAssignViewModel
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryUiState
import moe.boundless.feature.library.LibraryUpdatesEvent
import moe.boundless.feature.library.LibraryUpdatesUiState
import moe.boundless.feature.library.LibraryUpdatesViewModel
import moe.boundless.feature.library.LibraryViewModel
import moe.boundless.feature.library.libraryFeatureModule
import moe.boundless.feature.search.SearchEvent
import moe.boundless.feature.search.SearchUiState
import moe.boundless.feature.search.SearchViewModel
import moe.boundless.feature.search.searchFeatureModule
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.SeriesViewModel
import moe.boundless.feature.series.seriesFeatureModule
import moe.boundless.feature.settings.SettingsEvent
import moe.boundless.feature.settings.SettingsUiState
import moe.boundless.feature.settings.SettingsViewModel
import moe.boundless.feature.settings.appearance.AppearanceEvent
import moe.boundless.feature.settings.appearance.AppearanceUiState
import moe.boundless.feature.settings.appearance.AppearanceViewModel
import moe.boundless.feature.settings.appearance.LookEnvironmentHub
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.feature.settings.settingsFeatureModule
import moe.boundless.feature.shell.AppLinkRequests
import moe.boundless.feature.shell.NavigationSettingsEvent
import moe.boundless.feature.shell.NavigationSettingsUiState
import moe.boundless.feature.shell.NavigationSettingsViewModel
import moe.boundless.feature.shell.ShellEvent
import moe.boundless.feature.shell.ShellUiState
import moe.boundless.feature.shell.ShellViewModel
import moe.boundless.feature.shell.TabSwitchRequests
import moe.boundless.feature.shell.shellFeatureModule
import moe.boundless.feature.sources.catalog.RepoCatalogEvent
import moe.boundless.feature.sources.catalog.RepoCatalogUiState
import moe.boundless.feature.sources.catalog.RepoCatalogViewModel
import moe.boundless.feature.sources.home.SourcesHomeEvent
import moe.boundless.feature.sources.home.SourcesHomeUiState
import moe.boundless.feature.sources.home.SourcesHomeViewModel
import moe.boundless.feature.sources.settings.SourceSettingsEvent
import moe.boundless.feature.sources.settings.SourceSettingsUiState
import moe.boundless.feature.sources.settings.SourceSettingsViewModel
import moe.boundless.feature.sources.sourcesFeatureModule
import org.koin.core.Koin
import org.koin.core.KoinApplication
import org.koin.core.module.Module
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.test.assertIs
import kotlin.test.fail
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The real object graph the apps build, with only the edges replaced: the network (a [FakeNetwork]), the error log and the
 * tracer (so a test can read them), the clock (an [OffsetClock] a test moves forward), the database driver (a [CountingDriver]
 * over a database file under the settings of a device) and who is signed in (the seam the account slice fills). The database, the read marks,
 * the library, the history, the secret store, the preferences, the installer, the HTTP client, the script engine on real
 * QuickJS, the runtime, the content rules, the update runner and the feature modules are the production ones. [extra] is a
 * module bound after all of them, for a test that replaces one more edge (the scale tests put a fake source runtime there).
 *
 * The state holders run as they do in an app: their scope is a single threaded "main" lane, their work goes to the default
 * dispatcher, and a source runs on its own thread. A test therefore waits for a state in real time with [Screen.await].
 */
internal class RealGraph(
    signedIn: Boolean = false,
    extra: Module? = null,
) {
    val network = FakeNetwork()
    val log = ThreadSafeErrorLog()
    val spans = RecordingSpans()
    val account = FakeAccountGate(signedIn)
    val clock = OffsetClock()
    private val databaseFile: Path = Files.createTempFile("boundless-flow", ".db")
    val sql = CountingDriver(createFileDriver(databaseFile.toString()))

    private val screens = CopyOnWriteArrayList<ViewModelStore>()
    private val published = LinkedHashMap<String, PublishedSource>()
    private val app: KoinApplication

    init {
        FlowMain.ensureSet()
        app =
            koinApplication {
                modules(
                    commonModule,
                    tracingModule,
                    jsModule,
                    databaseModule,
                    securityModule,
                    webViewHostModule,
                    preferencesModule,
                    module {
                        single<HttpTransport> { network }
                        single<HttpFetcher> { network }
                        // The account repository of the Settings graph sends it with every request.
                        single(UserAgentQualifier) { "BoundlessIntegrationTest/1.0" }
                    },
                    contentModule,
                    libraryModule,
                    imagesModule,
                    sourcesDataModule,
                    sourcesFeatureModule,
                    browseFeatureModule,
                    seriesFeatureModule,
                    settingsFeatureModule,
                    libraryFeatureModule,
                    historyFeatureModule,
                    searchFeatureModule,
                    shellFeatureModule,
                    // Last, so each replaces the binding of the module that came before it.
                    module {
                        single<ErrorLog> { log }
                        single<Tracer> { spans }
                        single<AccountGate> { account }
                        single<Clock> { clock }
                        single<SqlDriver> { sql }
                    },
                    *listOfNotNull(extra).toTypedArray(),
                )
            }
    }

    val koin: Koin = app.koin

    val runtime: SourceRuntime = koin.get()
    val installer: SourceInstaller = koin.get()
    val catalog: SourceCatalogRepository = koin.get()
    val installed: InstalledSourceRepository = koin.get()
    val settings: SourceSettingsRepository = koin.get()
    val savedRepos: SavedRepoRepository = koin.get()
    val secrets: SecretStore = koin.get()
    val contentPreferences: ContentPreferences = koin.get()
    val appPreferences: AppPreferences = koin.get()

    // The library and its neighbours, as the screens get them

    val database: BoundlessDatabase = koin.get()
    val readMarks: ReadMarks = koin.get()
    val library: LibraryRepository = koin.get()
    val pages: LibraryPages = koin.get()
    val categories: CategoryRepository = koin.get()
    val history: ReadingHistory = koin.get()
    val recorder: ReadingRecorder = koin.get()
    val incognito: IncognitoSession = koin.get()
    val updateRunner: LibraryUpdateRunner = koin.get()
    val updateStatus: LibraryUpdateStatusStore = koin.get()
    val libraryPreferences: LibraryPreferences = koin.get()
    val historyPreferences: HistoryPreferences = koin.get()
    val updatePreferences: LibraryUpdatePreferences = koin.get()
    val libraryContentPreferences: LibraryContentPreferences = koin.get()
    val navLayoutPreferences: NavLayoutPreferences = koin.get()
    val sidebarPreferences: SidebarPreferences = koin.get()
    val searchPreferences: SearchPreferences = koin.get()
    val searchHistory: SearchHistory = koin.get()
    val tabRequests: TabSwitchRequests = koin.get()
    val linkRequests: AppLinkRequests = koin.get()

    // The look: the stored choices, what the OS feeds, the service that resolves them and the blobs a backup restore writes

    val appearancePreferences: AppearancePreferences = koin.get()
    val lookHub: LookEnvironmentHub = koin.get()
    val lookService: LookService = koin.get()
    val preferenceBlobs: PreferenceBlobs = koin.get()
    val retainedBlobs: RetainedBlobs = koin.get()

    // Screens

    fun sourcesHome(): Screen<SourcesHomeUiState, SourcesHomeEvent> =
        open<SourcesHomeViewModel, SourcesHomeUiState, SourcesHomeEvent> {
            koin.get()
        }

    fun repoCatalog(repoUrl: String = REPO_URL): Screen<RepoCatalogUiState, RepoCatalogEvent> =
        open<RepoCatalogViewModel, RepoCatalogUiState, RepoCatalogEvent> {
            koin.get { parametersOf(repoUrl) }
        }

    fun sourceSettings(sourceId: String): Screen<SourceSettingsUiState, SourceSettingsEvent> =
        open<SourceSettingsViewModel, SourceSettingsUiState, SourceSettingsEvent> {
            koin.get { parametersOf(sourceId) }
        }

    fun browseHome(): Screen<BrowseHomeUiState, BrowseHomeEvent> =
        open<BrowseHomeViewModel, BrowseHomeUiState, BrowseHomeEvent> { koin.get() }

    fun sourceBrowse(sourceId: String): Screen<SourceBrowseUiState, SourceBrowseEvent> =
        open<SourceBrowseViewModel, SourceBrowseUiState, SourceBrowseEvent> {
            koin.get { parametersOf(sourceId) }
        }

    fun series(series: SeriesRef): Screen<SeriesUiState, SeriesEvent> =
        open<SeriesViewModel, SeriesUiState, SeriesEvent> {
            koin.get { parametersOf(series) }
        }

    fun settingsScreen(): Screen<SettingsUiState, SettingsEvent> = open<SettingsViewModel, SettingsUiState, SettingsEvent> { koin.get() }

    fun appearanceScreen(): Screen<AppearanceUiState, AppearanceEvent> =
        open<AppearanceViewModel, AppearanceUiState, AppearanceEvent> {
            koin.get()
        }

    fun libraryScreen(): Screen<LibraryUiState, LibraryEvent> = open<LibraryViewModel, LibraryUiState, LibraryEvent> { koin.get() }

    fun categoriesScreen(): Screen<CategoriesUiState, CategoriesEvent> =
        open<CategoriesViewModel, CategoriesUiState, CategoriesEvent> {
            koin.get()
        }

    /** The assignment sheet for [titles], which are its one parameter. */
    fun categoryAssign(titles: List<SeriesRef>): Screen<CategoryAssignUiState, CategoryAssignEvent> =
        open<CategoryAssignViewModel, CategoryAssignUiState, CategoryAssignEvent> {
            koin.get { parametersOf(titles) }
        }

    fun libraryUpdatesScreen(): Screen<LibraryUpdatesUiState, LibraryUpdatesEvent> =
        open<LibraryUpdatesViewModel, LibraryUpdatesUiState, LibraryUpdatesEvent> {
            koin.get()
        }

    fun historyScreen(): Screen<HistoryUiState, HistoryEvent> = open<HistoryViewModel, HistoryUiState, HistoryEvent> { koin.get() }

    fun searchScreen(): Screen<SearchUiState, SearchEvent> = open<SearchViewModel, SearchUiState, SearchEvent> { koin.get() }

    /** The shell, which takes whether this is a Mac as its one parameter. */
    fun shellScreen(isMac: Boolean = false): Screen<ShellUiState, ShellEvent> =
        open<ShellViewModel, ShellUiState, ShellEvent> { koin.get { parametersOf(isMac) } }

    /** The shell asked for with no parameter, as a root that never says whether it is a Mac would. */
    fun shellScreenWithoutParameter(): Screen<ShellUiState, ShellEvent> = open<ShellViewModel, ShellUiState, ShellEvent> { koin.get() }

    fun navigationSettingsScreen(): Screen<NavigationSettingsUiState, NavigationSettingsEvent> =
        open<NavigationSettingsViewModel, NavigationSettingsUiState, NavigationSettingsEvent> {
            koin.get()
        }

    private inline fun <reified VM : ScreenViewModel<S, E>, S : Any, E : Any> open(noinline create: () -> VM): Screen<S, E> {
        val store = ViewModelStore()
        screens += store
        val factory = viewModelFactory { addInitializer(VM::class) { create() } }
        return Screen(ViewModelProvider.create(store, factory)[VM::class], store)
    }

    // Repository

    /** Serves [source] and lists it in the repository's manifest, replacing an earlier publication of the same id. */
    fun publish(source: PublishedSource) {
        published[source.id] = source
        network.serve("$REPO_URL/${source.id}/index.js", source.code)
        network.serve("$REPO_URL/versioning.json", manifestOf(published.values))
    }

    /** The listing the catalog reads out of the published manifest, through the real fetcher seam and parser. */
    suspend fun listing(id: String): SourceListing = catalog.fetchSources(REPO_URL).ok().first { it.id == id }

    /** Publishes [source] and installs it the way a reader does: read the catalog, then install a listing. */
    suspend fun install(source: PublishedSource): InstalledSource {
        publish(source)
        return installer.install(REPO_URL, listing(source.id)).ok()
    }

    /** The client for an installed source, which loads its engine on real QuickJS the first time. */
    suspend fun client(sourceId: String): SourceClient = runtime.clientFor(sourceId).ok()

    /** Ends every screen, drops every loaded engine and closes the container. */
    suspend fun close() {
        screens.forEach { it.clear() }
        installed.installed.first().forEach { runtime.invalidate(it.id) }
        app.close()
        sql.close()
        listOf("", "-wal", "-shm", "-journal").forEach { Files.deleteIfExists(Path.of("$databaseFile$it")) }
    }
}

/**
 * The one "main" thread of the flow tests. It is set once and never reset, because a screen that has left can still have a
 * task queued for it, and that task must find a main dispatcher when it runs.
 */
@OptIn(ExperimentalCoroutinesApi::class)
private object FlowMain {
    init {
        val thread = Executors.newSingleThreadExecutor { task -> Thread(task, "flow-main").apply { isDaemon = true } }
        Dispatchers.setMain(thread.asCoroutineDispatcher())
    }

    fun ensureSet() = Unit
}

/** Runs [block] on real threads and real time against a fresh [RealGraph], and tears it down after. */
internal fun flowTest(
    signedIn: Boolean = false,
    extra: Module? = null,
    budget: Duration = TEST_BUDGET,
    block: suspend CoroutineScope.(RealGraph) -> Unit,
) = runBlocking {
    withTimeout(budget) {
        val graph = RealGraph(signedIn, extra)
        try {
            block(graph)
        } finally {
            withContext(NonCancellable) { graph.close() }
        }
    }
}

private val TEST_BUDGET = 90.seconds * perfBudgetScale

/** The value of a success. */
internal fun <T> Outcome<T>.ok(): T {
    if (this is Outcome.Failure) fail("Expected a success, got $error")
    return assertIs<Outcome.Success<T>>(this).value
}

/** The error of a failure. */
internal fun Outcome<*>.error() = assertIs<Outcome.Failure>(this).error
