package moe.boundless.feature.library

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryFilters
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.library.OfflineStart
import moe.boundless.core.model.library.TitleDetails
import moe.boundless.core.model.library.TitleOverrides
import moe.boundless.core.model.library.forLibrary
import moe.boundless.core.model.library.seriesOfLibraryKey
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.preferences.ChapterBookmarks
import moe.boundless.core.preferences.CustomCovers
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.preferences.LibraryPreferences
import moe.boundless.core.preferences.TitleOverrideStore
import moe.boundless.core.preferences.setDetails
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.TraceSpan
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.downloads.DownloadNetwork
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.data.library.CategoryRepository
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.library.screen.LibraryBulk
import moe.boundless.feature.library.screen.LibraryGate
import moe.boundless.feature.library.screen.LibraryLoader
import moe.boundless.feature.library.screen.LibraryModel
import moe.boundless.feature.library.screen.LibraryOpener
import moe.boundless.feature.library.screen.LibraryQueries
import moe.boundless.feature.library.screen.LibrarySelector
import moe.boundless.feature.library.screen.LibraryUpdateChecks
import moe.boundless.feature.library.screen.Shelves
import moe.boundless.feature.library.screen.shelvesOf
import moe.boundless.feature.library.screen.whileOn
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

/** Ticks of the library that come closer than this are one refresh. */
private val TICK_WINDOW = 500.milliseconds

/** The rows read at a time when gathering the titles of missing sources. */
private const val MISSING_PAGE = 200
private const val PREVIEW_PAGE = 24

/**
 * State holder of the Library tab (design sections 4, 5.1 and 6): the rail, the narrowing, the sort, the paged cards under the
 * content rules, the Continue row, selection with the bulk actions, and the update check.
 *
 * Every change to the screen runs on one lane of the default dispatcher, one step at a time: the events of the reader, the
 * stores' answers and the pages that come back, so nothing here needs a lock and no mapping happens on the main thread. A step
 * never waits for a store: a page is its own coroutine and a newer one drops its answer. The state is built on the lane and set on
 * the main dispatcher.
 *
 * The screen works only while it is started. A change in the library is acted on only then, at once the first time and then at
 * most every half second, with one page call for the whole loaded list; a reader writing a place every few seconds over this
 * screen costs it nothing. A start after a stop reads the list once.
 */
public class LibraryViewModel internal constructor(
    private val library: LibraryRepository,
    private val pages: LibraryPages,
    private val categories: CategoryRepository,
    history: ReadingHistory,
    readMarks: ReadMarks,
    private val preferences: LibraryPreferences,
    libraryContent: LibraryContentPreferences,
    content: ContentAccess,
    installed: InstalledSourceRepository,
    runtime: SourceRuntime,
    private val updateRunner: LibraryUpdateRunner,
    tracer: Tracer,
    dispatchers: DispatcherProvider,
    private val clock: Clock,
    downloadStore: DownloadStore? = null,
    stars: ChapterBookmarks? = null,
    private val titleOverrides: TitleOverrideStore? = null,
    customCovers: CustomCovers? = null,
    /** What kind of connection the device has, to start on Downloaded offline. Null starts nowhere. */
    private val network: DownloadNetwork? = null,
) : ScreenViewModel<LibraryUiState, LibraryEvent>() {
    private val mutableState = MutableStateFlow(LibraryUiState())
    override val state: StateFlow<LibraryUiState> = mutableState.asStateFlow()

    private val lane = dispatchers.default.limitedParallelism(1)
    private val ids = IdSequence()

    // Used on the main thread only.
    private var firstLoad: TraceSpan? = tracer.begin(TraceNames.SCREEN_LIBRARY)

    // Visibility: true from creation. A flow that must not run while the screen is hidden is collected through it.
    private val started = MutableStateFlow(true)

    // Everything below belongs to the lane. [downloaded] is how many chapters of each title are on the device, laid over the cards.
    private var downloaded: Map<SeriesRef, Int> = emptyMap()
    private val model = LibraryModel(seed = clock.now().toEpochMilliseconds())
    private val loader = LibraryLoader(model, pages, viewModelScope, lane, tracer, ::publish)
    private val bulk = LibraryBulk(model, library, readMarks, runtime, viewModelScope, lane, ::tell, ::publish)
    private val opener = LibraryOpener(model, history, readMarks, pages, runtime, ids, viewModelScope, lane, ::tell, ::publish)
    private val selector = LibrarySelector(model, ::publish)
    private val updates = LibraryUpdateChecks(model, updateRunner, viewModelScope, lane, ::tell, ::publish)

    init {
        viewModelScope.launch(lane) {
            preferences.settings.distinctUntilChanged().collect { settingsChanged(it) }
        }
        viewModelScope.launch(lane) {
            combine(content.rules, libraryContent.actions) { rules, actions -> rules.forLibrary(actions) }
                .distinctUntilChanged()
                .collect { next ->
                    model.rules = next
                    model.rulesRead = true
                    gateChanged()
                }
        }
        viewModelScope.launch(lane) {
            installed.installed.collect { next ->
                model.installed = next
                model.installedRead = true
                gateChanged()
            }
        }
        viewModelScope.launch(lane) {
            started.whileOn { shelvesOf(categories, library) }.collect { shelvesChanged(it) }
        }
        viewModelScope.launch(lane) {
            // The first change is acted on at once. The collector then waits out the window, and the changes that came meanwhile
            // are held as one, so the next is the trailing refresh and a quiet half second starts the cycle again.
            started.whileOn { pages.changes }.collect {
                libraryChanged()
                delay(TICK_WINDOW)
            }
        }
        downloadStore?.let { store ->
            viewModelScope.launch(lane) {
                started.whileOn { store.observeCompletedCounts().distinctUntilChanged() }.collect { counts ->
                    downloaded = counts
                    publish()
                }
            }
        }
        stars?.let { bookmarks ->
            // A star made on a series page moves the titles of the Bookmarked filter, which no table change tells the list about.
            viewModelScope.launch(lane) {
                started
                    .whileOn {
                        bookmarks.stars
                            .map { it.titles() }
                            .distinctUntilChanged()
                            .drop(1)
                    }.collect {
                        if (model.bookmarkedOnly) libraryChanged()
                    }
            }
        }
        titleOverrides?.let { store ->
            // A rename changes what a search finds, so the list is asked again while a search is typed; without one it is only drawn again.
            viewModelScope.launch(lane) {
                started
                    .whileOn { store.overrides.distinctUntilChanged() }
                    .collect { next ->
                        val needle = model.search.trim().lowercase()
                        val moved = needle.isNotEmpty() && next.keysMatching(needle) != model.titles.keysMatching(needle)
                        model.titles = next
                        if (moved) reconcile() else publish()
                    }
            }
        }
        customCovers?.let { covers ->
            viewModelScope.launch(lane) {
                started.whileOn { covers.covers.distinctUntilChanged() }.collect { next ->
                    model.covers = next
                    publish()
                }
            }
        }
        viewModelScope.launch(lane) {
            started.whileOn { updateRunner.progress }.collect {
                model.update = it
                publish()
            }
        }
    }

    override fun onEvent(event: LibraryEvent) {
        viewModelScope.launch(lane) { handle(event) }
    }

    override fun onCleared() {
        endFirstLoad()
        super.onCleared()
    }

    private fun handle(event: LibraryEvent) {
        when (event) {
            is LibraryEvent.SelectTab -> selectTab(event.id)
            is LibraryEvent.Search -> narrow { model.search = event.text }
            is LibraryEvent.SetProgressFilter -> narrow { model.progress = event.filter }
            is LibraryEvent.ToggleSource -> narrow { model.sourceIds = model.sourceIds.toggled(event.sourceId) }
            is LibraryEvent.ToggleStatus -> narrow { model.statuses = model.statuses.toggled(event.status) }
            is LibraryEvent.SetBookmarkedOnly -> narrow { model.bookmarkedOnly = event.enabled }
            LibraryEvent.EditDetails -> editDetails()
            is LibraryEvent.SaveDetails -> saveDetails(event)
            LibraryEvent.DismissDetails -> clear { model.details = null }
            is LibraryEvent.SetContentType -> write { it.copy(contentType = event.type) }
            LibraryEvent.ClearFilters -> clearFilters()
            is LibraryEvent.SetSort -> setSort(event.key)
            is LibraryEvent.SetDisplayMode -> write { it.copy(displayMode = event.mode) }
            is LibraryEvent.SetDensity -> write { it.copy(density = event.density) }
            is LibraryEvent.SetBadges -> write { it.copy(badges = event.badges) }
            is LibraryEvent.SetProgressReadout -> write { it.copy(progressReadout = event.readout) }
            LibraryEvent.LoadMore -> loader.loadMore()
            LibraryEvent.PreviewChips -> previewChips()
            LibraryEvent.Retry -> retry()
            LibraryEvent.Refresh -> updates.pull()
            LibraryEvent.CheckForUpdates -> updates.check()
            is LibraryEvent.OpenTitle -> openTitle(event.key)
            is LibraryEvent.Resume -> seriesOfLibraryKey(event.key)?.let(opener::resume)
            is LibraryEvent.RevealCover -> reveal(event.key)
            is LibraryEvent.ChooseChapter -> opener.choose(event.chapterId)
            LibraryEvent.DismissChapterChoices -> opener.dismiss()
            is LibraryEvent.StartSelection -> selector.pick(event.key, enter = true)
            is LibraryEvent.ToggleSelected -> selector.pick(event.key, enter = false)
            LibraryEvent.SelectAll -> selector.selectAll()
            LibraryEvent.InvertSelection -> selector.invert()
            LibraryEvent.ClearSelection -> selector.clear()
            LibraryEvent.RemoveSelected -> bulk.removeSelected()
            LibraryEvent.MoveSelectedToCategory -> moveSelected()
            LibraryEvent.MigrateSelected -> migrateSelected()
            LibraryEvent.MigrateMissing -> migrateMissing()
            LibraryEvent.DismissHealth -> dismissHealth()
            LibraryEvent.MarkSelectedRead -> bulk.markSelectedRead()
            LibraryEvent.MarkSelectedUnread -> bulk.markSelectedUnread()
            LibraryEvent.TogglePinSelected -> bulk.togglePinSelected()
            LibraryEvent.OpenCategories -> request(LibraryDestination.ManageCategories)
            LibraryEvent.FindMissingSources -> request(LibraryDestination.FindMissingSources)
            LibraryEvent.OpenMergeDuplicates -> request(LibraryDestination.MergeDuplicates)
            LibraryEvent.OpenUpdateSettings -> request(LibraryDestination.OpenUpdateSettings)
            LibraryEvent.ScreenStarted -> start()
            LibraryEvent.ScreenStopped -> started.value = false
            is LibraryEvent.MessageShown -> if (model.message?.id == event.id) clear { model.message = null }
            is LibraryEvent.NavHandled -> if (model.navRequest?.id == event.id) clear { model.navRequest = null }
        }
    }

    // What the stores tell

    private fun settingsChanged(next: LibrarySettings) {
        model.settings = next
        // Turning the filter chips off puts a picked chip away with them (the Flutter Show Filter Chips switch).
        if (!next.showFilterChips) model.progress = LibraryProgressFilter.All
        reconcile()
    }

    private fun gateChanged() {
        model.gate = LibraryGate.of(model.rules, model.installed)
        reconcile()
    }

    private fun shelvesChanged(next: Shelves) {
        model.summaries = next.summaries
        model.uncategorized = next.uncategorized
        model.total = next.total
        reconcile()
    }

    /** The library changed. Acted on while started only, and the collector has already thinned the ticks. */
    private fun libraryChanged() {
        if (!model.begun || !started.value) return
        loader.refresh()
        publish()
    }

    /**
     * Brings the loaded list in line with the inputs: the first page once everything has been read, a restart when the query moved,
     * a refresh when the rules decide differently, and the Continue row when it came or went. Nothing loads while stopped; the
     * start does it. [forceRefresh] is the start after a stop, which reads the list once even when nothing moved.
     */
    private fun reconcile(forceRefresh: Boolean = false) {
        if (!model.inputsReady) return
        model.refreshTabs()
        if (started.value) {
            when {
                !model.begun -> {
                    model.begun = true
                    loader.restart()
                    viewModelScope.launch(lane) { startOnDownloadedWhenOffline() }
                }

                model.query() != model.loadedQuery -> {
                    loader.restart()
                }

                forceRefresh || model.gate != model.loadedGate -> {
                    loader.refresh()
                }

                model.continueShown() != model.loadedContinue -> {
                    if (model.continueShown()) loader.refresh() else dropContinue()
                }
            }
        }
        publish()
    }

    private fun dropContinue() {
        model.continueReading = emptyList()
        model.loadedContinue = false
    }

    // Events

    private fun start() {
        if (started.value) return
        started.value = true
        reconcile(forceRefresh = model.begun)
    }

    private inline fun narrow(change: () -> Unit) {
        change()
        reconcile()
    }

    private fun selectTab(id: String) {
        if (model.tabs.none { it.id == id }) return
        narrow { model.selectedTab = id }
    }

    private fun clearFilters() {
        model.progress = LibraryProgressFilter.All
        model.sourceIds = emptySet()
        model.statuses = emptySet()
        model.bookmarkedOnly = false
        model.search = ""
        write { it.copy(contentType = LibraryContentType.All) }
        reconcile()
    }

    /** Applies [change] to the settings the screen holds at once, and saves it. The store's own echo then changes nothing. */
    private fun write(change: (LibrarySettings) -> LibrarySettings) {
        val current = model.settings ?: return
        val next = change(current)
        if (next == current) return
        model.settings = next
        reconcile()
        viewModelScope.launch { withContext(NonCancellable) { preferences.update(change) } }
    }

    /** The Flutter `setSortBy`, saved: a new key starts ascending, the key in force reverses, random has no direction. */
    private fun setSort(key: LibrarySortKey) {
        val current = model.settings ?: return
        val sort = LibraryQueries.nextSort(current.sort, key)
        write { it.copy(sort = sort) }
    }

    private fun retry() {
        when {
            model.error != null -> loader.restart()
            model.pagingError != null -> if (model.cursor != null) loader.loadMore() else loader.refresh()
            else -> return
        }
        publish()
    }

    private fun openTitle(key: String) {
        val card = model.cards.firstOrNull { it.key == key }
        val series = card?.series ?: model.continueReading.firstOrNull { it.key == key }?.series ?: return
        if (card?.coverBlurred == true) return
        request(LibraryDestination.OpenSeries(series))
    }

    private fun reveal(key: String) {
        if (model.reveal(key)) publish()
    }

    private fun moveSelected() {
        val series = selector.take()
        if (series.isEmpty()) return
        request(LibraryDestination.AssignCategories(series))
    }

    private fun migrateSelected() {
        val series = selector.take()
        if (series.isEmpty()) return
        request(LibraryDestination.Migrate(series))
    }

    // The banner's Migrate: every saved title of a source that is not installed, read from the database page by page.
    private fun migrateMissing() {
        val health = model.health() ?: return
        viewModelScope.launch(lane) {
            val series = ArrayList<SeriesRef>()
            var cursor: LibraryCursor? = null
            do {
                val query = LibraryQuery(filters = LibraryFilters(sourceIds = health.sources.mapTo(HashSet()) { it.sourceId }))
                val page = (pages.page(query, cursor, MISSING_PAGE) as? Outcome.Success)?.value ?: break
                page.rows.mapTo(series) { it.series }
                cursor = page.next
            } while (cursor != null)
            if (series.isEmpty()) return@launch
            request(LibraryDestination.Migrate(series, matchTarget = true))
        }
    }

    // The first titles of every other chip, read when a sideways swipe begins, so the next chip is on screen beside the one in front.
    private fun previewChips() {
        viewModelScope.launch(lane) {
            val gate = model.gate
            val out = LinkedHashMap<LibraryProgressFilter, List<LibraryCard>>()
            for (filter in LibraryProgressFilter.entries) {
                if (filter == model.progress) continue
                val page =
                    (pages.page(model.query().copy(progress = filter), null, PREVIEW_PAGE, gate.visibility) as? Outcome.Success)?.value
                        ?: continue
                val cards = ArrayList<LibraryCard>()
                moe.boundless.feature.library.screen.LibraryCards
                    .appendTo(cards, HashSet(), page.rows, gate, model.revealed)
                out[filter] = cards
            }
            model.previews = out
            model.previewBase = model.query().copy(progress = LibraryProgressFilter.All)
            publish()
        }
    }

    private fun dismissHealth() {
        val key = model.health()?.key ?: return
        write { it.copy(dismissedHealthKey = key) }
    }

    // Publishing

    private fun request(destination: LibraryDestination) {
        model.navRequest = NavRequest(ids.next(), destination)
        publish()
    }

    // Once per launch, after the first list is asked for: with nothing picked, something downloaded and no connection, the Library
    // starts on its Downloaded chip.
    private suspend fun startOnDownloadedWhenOffline() {
        val connection = network ?: return
        val read = model.settings ?: return
        if (!read.openDownloadedWhenOffline || !read.showFilterChips || model.progress != LibraryProgressFilter.All) return
        val kind = connection.refresh()
        if (kind != NetworkClass.None) return
        val probe = model.query().copy(progress = LibraryProgressFilter.Downloaded)
        val any =
            (pages.page(probe, null, 1, model.gate.visibility) as? Outcome.Success)
                ?.value
                ?.rows
                ?.isNotEmpty() == true
        val chosen = model.progress != LibraryProgressFilter.All
        if (OfflineStart.shouldPreselectDownloaded(read.openDownloadedWhenOffline, read.showFilterChips, chosen, any, kind)) {
            narrow { model.progress = LibraryProgressFilter.Downloaded }
        }
    }

    // Edit Details

    private fun editDetails() {
        val key = model.selection.keys.singleOrNull() ?: return
        val card = model.cards.firstOrNull { it.key == key } ?: return
        val own = model.titles[card.series]
        val unlocked = model.rules.settings.unrestrictedUnlocked
        model.details =
            LibraryDetails(
                series = card.series,
                details =
                    TitleDetails(
                        originalTitle = card.title,
                        title = own?.title.orEmpty(),
                        rating = own?.rating,
                        ratingChoices = TitleOverrides.ratingChoices(unlocked, own?.rating),
                    ),
            )
        publish()
    }

    private fun saveDetails(event: LibraryEvent.SaveDetails) {
        val sheet = model.details ?: return
        model.details = null
        publish()
        val store = titleOverrides ?: return
        viewModelScope.launch {
            withContext(NonCancellable) { store.setDetails(sheet.series, event.title, event.rating, clock.now().toEpochMilliseconds()) }
        }
    }

    // The reader's own title and cover laid over the cards. A card they changed nothing for is the same card.
    private fun LibraryUiState.withLook(): LibraryUiState {
        if (model.titles.entries.isEmpty() && model.covers.isEmpty()) return this
        return copy(
            cards =
                cards.map { card ->
                    looked(card.series, card.key, card.title, card.cover)?.let { (t, c) -> card.copy(title = t, cover = c) } ?: card
                },
            continueReading =
                continueReading.map { card ->
                    looked(card.series, card.key, card.title, card.cover)?.let { (t, c) -> card.copy(title = t, cover = c) } ?: card
                },
        )
    }

    private fun looked(
        series: SeriesRef,
        key: String,
        title: String,
        cover: ImageRef?,
    ): Pair<String, ImageRef?>? {
        val named = model.titles.displayTitle(series, title)
        val picked = model.covers[key]?.let { ImageRef(url = it) }
        if (named == title && picked == null) return null
        return named to (picked ?: cover)
    }

    private fun tell(
        text: String,
        isError: Boolean,
    ) {
        model.message = UserMessage(ids.next(), text, isError)
        publish()
    }

    private inline fun clear(change: () -> Unit) {
        change()
        publish()
    }

    /** Builds the state on the lane and sets it on the main dispatcher, in order (design section 4). */
    private fun publish() {
        val next = model.toState().withDownloads().withLook()
        viewModelScope.launch {
            mutableState.value = next
            if (next.phase != LibraryPhase.Loading) endFirstLoad()
        }
    }

    // The badge is drawn only while its switch is on, so the cards of a reader who turned it off are the cards the model built.
    private fun LibraryUiState.withDownloads(): LibraryUiState {
        if (downloaded.isEmpty() || !look.badges.downloadedCount) return this
        return copy(cards = cards.map { card -> downloaded[card.series]?.let { card.copy(downloadedChapters = it) } ?: card })
    }

    private fun endFirstLoad() {
        firstLoad?.end()
        firstLoad = null
    }

    private fun <T> Set<T>.toggled(item: T): Set<T> = if (item in this) this - item else this + item
}
