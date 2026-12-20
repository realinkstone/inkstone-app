package moe.boundless.feature.series

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.common.runDetached
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.ReadingTimeEstimate
import moe.boundless.core.model.library.TitleDetails
import moe.boundless.core.model.library.TitleOverride
import moe.boundless.core.model.library.TitleOverrides
import moe.boundless.core.model.library.libraryKey
import moe.boundless.core.model.panorama.CoverPanorama
import moe.boundless.core.model.parseMangaStatus
import moe.boundless.core.preferences.ChapterBookmarks
import moe.boundless.core.preferences.ChapterListPreferences
import moe.boundless.core.preferences.CoverPanoramaPreferences
import moe.boundless.core.preferences.CustomCovers
import moe.boundless.core.preferences.LibraryPreferences
import moe.boundless.core.preferences.SeriesPagePreferences
import moe.boundless.core.preferences.StatisticsPreferences
import moe.boundless.core.preferences.TitleOverrideStore
import moe.boundless.core.preferences.observe
import moe.boundless.core.preferences.setDetails
import moe.boundless.core.preferences.setStarred
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.TraceSpan
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.downloads.DownloadQueue
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.LinkedSources
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.library.TrackerStatuses
import moe.boundless.data.metadata.MetadataRepository
import moe.boundless.data.sources.http.ResponseCacheInvalidator
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.series.chapters.LoadKind
import moe.boundless.feature.series.chapters.SeriesLoader
import moe.boundless.feature.series.chapters.SeriesPage
import moe.boundless.feature.series.chapters.SeriesVolumes
import moe.boundless.feature.series.chapters.heldHeader
import moe.boundless.feature.series.chapters.isOpenable
import moe.boundless.feature.series.chapters.offlineTitle
import moe.boundless.feature.series.chapters.seriesFacts
import moe.boundless.feature.series.library.ListedChapters
import moe.boundless.feature.series.library.ReadMarkEdits
import moe.boundless.feature.series.library.SeriesSaver
import kotlin.time.Clock

/**
 * State holder of one series page: the details, the chapter list with its filters and order, the read marks and the
 * Continue button, with the content rules applied to the title (design section 5.6), and the library behavior: the heart,
 * the read mark events, the question "Which chapter?" (section 5.4).
 *
 * Every change to the page runs on one lane of the default dispatcher, one step at a time: the events of the reader, the
 * installed list, the content rules, the preferences, the read marks and the answers of the source. So nothing here needs a
 * lock, and the list is built off the main thread. A step never waits for a source: a load is its own coroutine, and a newer
 * load drops the answer of an older one. The state is built on the lane and set on the main dispatcher.
 */
@OptIn(ExperimentalCoroutinesApi::class)
public class SeriesViewModel internal constructor(
    private val series: SeriesRef,
    runtime: SourceRuntime,
    installed: InstalledSourceRepository,
    content: ContentAccess,
    library: LibraryRepository,
    readMarks: ReadMarks,
    private val responseCache: ResponseCacheInvalidator,
    private val chapterPreferences: ChapterListPreferences,
    tracer: Tracer,
    dispatchers: DispatcherProvider,
    private val downloadStore: DownloadStore? = null,
    private val downloadQueue: DownloadQueue? = null,
    private val seriesPage: SeriesPagePreferences? = null,
    coverPanorama: CoverPanoramaPreferences? = null,
    linkedSources: LinkedSources? = null,
    libraryPreferences: LibraryPreferences? = null,
    private val metadata: MetadataRepository? = null,
    private val stars: ChapterBookmarks? = null,
    private val titleOverrides: TitleOverrideStore? = null,
    private val customCovers: CustomCovers? = null,
    history: ReadingHistory? = null,
    statistics: StatisticsPreferences? = null,
    private val trackerStatuses: TrackerStatuses? = null,
) : ScreenViewModel<SeriesUiState, SeriesEvent>() {
    private val mutableState = MutableStateFlow(SeriesUiState())
    override val state: StateFlow<SeriesUiState> = mutableState.asStateFlow()

    private val lane = dispatchers.default.limitedParallelism(1)
    private val ids = IdSequence()

    // Used on the main thread only.
    private var firstLoad: TraceSpan? = tracer.begin(TraceNames.SCREEN_SERIES)

    // Everything below belongs to the lane.
    private val page = SeriesPage()
    private val loader =
        SeriesLoader(
            series,
            runtime,
            page,
            ids,
            viewModelScope,
            lane,
            ::chaptersListed,
            ::publish,
            offline = { offlineTitle(series, downloadStore, library) },
            heldHeader = { heldHeader(series, downloadStore, library) },
        )
    private val saver = SeriesSaver(series, library, linkedSources, page, ids, viewModelScope, lane, ::publish, trackerStatuses)
    private val edits = ReadMarkEdits(series, readMarks, page, ids, viewModelScope, lane, ::publish)
    private val listed = ListedChapters(series, library, readMarks, viewModelScope, lane)
    private val volumes = SeriesVolumes(series, runtime, readMarks, page, viewModelScope, lane, ::publish)
    private var sourceRead = false
    private var openable: Boolean? = null

    // What the device holds of this title, by chapter id; laid over the rows when the state is built.
    private var downloads: Map<String, ChapterDownload> = emptyMap()

    // The ids of the chapters the reader starred; laid over the rows the same way.
    private var starred: Set<String> = emptySet()

    // The history rows, for the time left line, and whether the line is wanted.
    // The title's own rows, which the estimate reads first, and the whole history, followed only while the title has no average of
    // its own to go by.
    private var titleRecords: List<HistoryRecord> = emptyList()
    private var allRecords: List<HistoryRecord> = emptyList()
    private var estimateWanted = true
    private var estimateFor: EstimateKey? = null
    private var estimateText: String? = null

    // The reader's own title, rating and cover for this title, laid over the header when the state is built.
    private var ownTitle: TitleOverride? = null
    private var ownCover: String? = null

    init {
        viewModelScope.launch(lane) {
            installed.installed
                .map { list -> list.firstOrNull { it.id == series.sourceId } }
                .distinctUntilChangedBy { it?.seriesFacts() }
                .collect { found ->
                    page.source = found
                    sourceRead = true
                    reconcile()
                }
        }
        viewModelScope.launch(lane) {
            content.rules.distinctUntilChanged().collect { next ->
                page.rules = next
                reconcile()
            }
        }
        viewModelScope.launch(lane) {
            chapterPreferences.settings.distinctUntilChanged().collect { next ->
                page.updateSettings(next)
                publish()
            }
        }
        viewModelScope.launch(lane) {
            readMarks.observe(series).distinctUntilChanged().collect { next ->
                page.updateReadState(next)
                publish()
            }
        }
        seriesPage?.let { prefs ->
            viewModelScope.launch(lane) {
                var first = true
                prefs.settings.distinctUntilChanged().collect { next ->
                    // The reader's own choice of an open synopsis is read once, so a toggle on the page is not undone by a later write.
                    if (first) page.synopsisExpanded = next.synopsisExpanded(prefs.expandsSynopsisByDefault)
                    first = false
                    page.pageSettings = next
                    publish()
                }
            }
        }
        coverPanorama?.let { prefs ->
            page.panoramaSeed = CoverPanorama.seedHash("${series.sourceId}:${series.mangaId}")
            viewModelScope.launch(lane) {
                prefs.settings.distinctUntilChanged().collect { next ->
                    page.panoramaSettings = next
                    publish()
                }
            }
        }
        downloadStore?.let { store ->
            viewModelScope.launch(lane) {
                // A write that moved nothing the rows show (a byte count, a page total) draws nothing.
                store
                    .observeSeries(series)
                    .map { records -> records.associate { it.chapter.chapterId to ChapterDownload(it.status, it.progress) } }
                    .distinctUntilChanged()
                    .collect { next ->
                        downloads = next
                        publish()
                    }
            }
        }
        stars?.let { bookmarks ->
            viewModelScope.launch(lane) {
                bookmarks.observe(series).collect { ids ->
                    starred = ids
                    publish()
                }
            }
        }
        history?.let { read ->
            viewModelScope.launch(lane) {
                // This title's rows are followed. The whole history, rewritten on every page turn anywhere, read and mapped again each
                // time under the reader, is followed only while the estimate borrows the others' average.
                read
                    .observeSeries(series)
                    .flatMapLatest { rows ->
                        if (ReadingTimeEstimate.averageChapterMs(rows) != null) {
                            flowOf(rows to emptyList())
                        } else {
                            read.records.map { rows to it }
                        }
                    }.collect { (rows, all) ->
                        titleRecords = rows
                        allRecords = all
                        publish()
                    }
            }
        }
        statistics?.let { prefs ->
            viewModelScope.launch(lane) {
                prefs.settings.map { it.showReadingTimeEstimate }.distinctUntilChanged().collect {
                    estimateWanted = it
                    publish()
                }
            }
        }
        titleOverrides?.let { store ->
            viewModelScope.launch(lane) {
                store.overrides.map { it[series] }.distinctUntilChanged().collect { next ->
                    ownTitle = next
                    publish()
                }
            }
        }
        customCovers?.let { covers ->
            viewModelScope.launch(lane) {
                covers.covers.map { it[libraryKey(series)] }.distinctUntilChanged().collect { next ->
                    ownCover = next
                    publish()
                }
            }
        }
        libraryPreferences?.let { prefs ->
            viewModelScope.launch(lane) {
                prefs.settings.map { it.warnOnDuplicateAdd }.distinctUntilChanged().collect { warn ->
                    page.warnOnDuplicateAdd = warn
                }
            }
        }
        viewModelScope.launch(lane) {
            library.observeSaved(series).distinctUntilChanged().collect { saved ->
                page.inLibrary = saved
                publish()
            }
        }
    }

    override fun onEvent(event: SeriesEvent) {
        viewModelScope.launch(lane) { handle(event) }
    }

    override fun onCleared() {
        endFirstLoad()
        super.onCleared()
    }

    private fun handle(event: SeriesEvent) {
        when (event) {
            SeriesEvent.Retry -> retry()
            SeriesEvent.Refresh -> refresh()
            SeriesEvent.ToggleSynopsis -> toggleSynopsis()
            is SeriesEvent.PaneShown -> write { seriesPage?.setLastPane(event.pane) }
            is SeriesEvent.SetSort -> setSort(event.sort)
            is SeriesEvent.SearchChapters -> if (page.setQuery(event.text)) publish()
            SeriesEvent.ClearChapterFilters -> if (page.clearFilters()) publish()
            is SeriesEvent.SelectScanlator -> if (page.setScanlator(event.scanlator)) publish()
            is SeriesEvent.SelectLanguage -> if (page.setLanguage(event.language)) publish()
            is SeriesEvent.SetHideRead -> write { chapterPreferences.setHideRead(event.enabled) }
            is SeriesEvent.SetChapterGrid -> write { chapterPreferences.setGrid(event.enabled) }
            is SeriesEvent.SetMergeDuplicates -> write { chapterPreferences.setMergeDuplicates(event.enabled) }
            is SeriesEvent.OpenChapter -> openChapter(event.chapterId)
            is SeriesEvent.SetShowVolumes -> volumes.show(event.show)
            SeriesEvent.RetryVolumes -> volumes.load(force = true)
            is SeriesEvent.OpenVolume -> openVolume(event.volumeId)
            SeriesEvent.Resume -> resume()
            SeriesEvent.RevealCover -> if (page.reveal()) publish()
            SeriesEvent.ToggleLibrary -> saver.toggle()
            is SeriesEvent.ResolveDuplicate -> saver.resolve(event.choice)
            is SeriesEvent.SetChapterStarred -> setStarred(event)
            is SeriesEvent.SaveTitleDetails -> saveDetails(event)
            is SeriesEvent.SetCustomCover -> setCover(event)
            SeriesEvent.ResetCover -> resetCover()
            SeriesEvent.CoverPictureFailed -> coverPictureFailed()
            is SeriesEvent.SetChapterRead -> edits.setRead(event.chapterId, event.read)
            is SeriesEvent.SetChaptersRead -> edits.setReadAll(event.chapterIds, event.read)
            is SeriesEvent.MarkReadUpTo -> edits.markUpTo(event.chapterId)
            is SeriesEvent.DownloadChapters -> queueDownloads(event.chapterIds)
            SeriesEvent.DownloadAll -> queueDownloads(page.chapterIds())
            SeriesEvent.DownloadUnread -> queueDownloads(page.unreadIds())
            is SeriesEvent.DownloadNext -> queueDownloads(page.unreadIds().take(event.count.coerceAtLeast(0)))
            is SeriesEvent.DeleteDownloads -> removeDownloads(event.chapterIds)
            SeriesEvent.DeleteAllDownloads -> removeDownloads(downloads.keys.toList())
            SeriesEvent.MarkAllRead -> edits.markAllRead()
            SeriesEvent.MarkAllUnread -> edits.markAllUnread()
            is SeriesEvent.ChooseChapter -> chooseChapter(event.chapterId)
            SeriesEvent.DismissChapterChoices -> dismissChapterChoices()
            is SeriesEvent.MessageShown -> if (page.clearMessage(event.id)) publish()
            is SeriesEvent.NavHandled -> if (page.clearNavRequest(event.id)) publish()
        }
    }

    // The source and the rules

    /** Follows the installed list and the rules. Only a change of availability starts or stops a load. */
    private fun reconcile() {
        val rules = page.rules ?: return
        if (!sourceRead) return
        val next = isOpenable(page.source, rules)
        val before = openable
        openable = next
        when {
            next && before != true -> {
                loader.start(LoadKind.First)
            }

            !next && before != false -> {
                loader.stop()
                page.showUnavailable()
            }

            else -> {
                follow()
            }
        }
        publish()
    }

    /** The page stays as it is: take a new rating floor or setting into the gate, with no request. */
    private fun follow() {
        if (!page.regate()) return
        if (page.phase == SeriesPhase.Ready) loader.startDates() else loader.stopDates()
    }

    // Events

    private fun retry() {
        if (loader.isRunning) return
        when {
            page.phase == SeriesPhase.Failed -> loader.start(LoadKind.First)
            page.phase == SeriesPhase.Ready && page.hasChaptersError -> loader.start(LoadKind.ChaptersOnly)
            else -> return
        }
        publish()
    }

    private fun refresh() {
        if (loader.isRunning) return
        val kind =
            when (page.phase) {
                SeriesPhase.Ready -> LoadKind.Refresh
                SeriesPhase.Failed -> LoadKind.First
                else -> return
            }
        responseCache.invalidateAll()
        loader.start(kind)
        publish()
    }

    private fun toggleSynopsis() {
        page.synopsisExpanded = !page.synopsisExpanded
        publish()
    }

    /** A novel keeps the order the source gave, so the saved order, which belongs to comics, is left alone. */
    private fun setSort(sort: ChapterSort) {
        if (page.canSort) write { chapterPreferences.setNewestFirst(sort == ChapterSort.NewestFirst) }
    }

    private fun openChapter(chapterId: String) {
        if (requestChapter(chapterId)) publish()
    }

    /** Asks the navigation layer for the reader at [chapterId]. False, and nothing asked, for a chapter the list does not hold. */
    private fun requestChapter(chapterId: String): Boolean {
        if (page.phase != SeriesPhase.Ready || !page.hasChapter(chapterId)) return false
        page.navRequest = NavRequest(ids.next(), SeriesDestination.OpenChapter(ChapterRef(series, chapterId)))
        return true
    }

    /** Continue opens the resolved chapter, or asks "Which chapter?" when the saved position cannot be pinned to one. */
    private fun resume() {
        val button = page.resume ?: return
        val question = page.resumeQuestion()
        if (question == null) {
            openChapter(button.chapterId)
        } else {
            page.chapterChoices = question
            publish()
        }
    }

    /** The reader picked a chapter of the question: it opens from the top, which is what a request without a position does. */
    private fun chooseChapter(chapterId: String) {
        val question = page.chapterChoices ?: return
        if (question.choices.none { it.chapterId == chapterId }) return
        page.chapterChoices = null
        requestChapter(chapterId)
        publish()
    }

    private fun dismissChapterChoices() {
        if (page.chapterChoices == null) return
        page.chapterChoices = null
        publish()
    }

    /** The page took a chapter list: a saved title tells the library the total and drops the marks of chapters that are gone. */
    private fun chaptersListed() {
        val live = page.chapterIds()
        listed.noted(live.size, live.toSet())
        volumes.detailsChanged()
        volumes.refreshIfShowing()
    }

    /** Asks the navigation layer for the reader at a volume. It reads under the volumes' own id, never as a chapter of the title. */
    private fun openVolume(volumeId: String) {
        val ref = volumes.ref() ?: return
        if (page.phase != SeriesPhase.Ready || !page.hasVolume(volumeId)) return
        page.navRequest = NavRequest(ids.next(), SeriesDestination.OpenChapter(ChapterRef(ref, volumeId)))
        publish()
    }

    /** A saved choice finishes even when the reader leaves the screen. The page then follows it through the preferences. */
    private fun write(change: suspend () -> Unit) {
        viewModelScope.launch { withContext(NonCancellable) { change() } }
    }

    // Stars

    private fun setStarred(event: SeriesEvent.SetChapterStarred) {
        val bookmarks = stars ?: return
        if (page.phase != SeriesPhase.Ready || !page.hasChapter(event.chapterId)) return
        write { bookmarks.setStarred(series, listOf(event.chapterId), event.starred, Clock.System.now().toEpochMilliseconds()) }
    }

    /** The state with the stars laid over the rows. A title with none keeps the list the page built. */
    private fun SeriesUiState.withStars(): SeriesUiState {
        if (starred.isEmpty()) return this
        return copy(chapters = chapters.copy(rows = chapters.rows.map { if (it.id in starred) it.copy(isStarred = true) else it }))
    }

    // About how long the unread chapters will take, kept while neither the history, the unread count nor the medium moved.
    private fun SeriesUiState.withTimeLeft(): SeriesUiState {
        val head = header
        val all = allRecords
        if (!estimateWanted || head == null || phase != SeriesPhase.Ready || (titleRecords.isEmpty() && all.isEmpty())) {
            return copy(timeLeft = null)
        }
        val key = EstimateKey(titleRecords, all, page.unreadIds().size, head.medium == SourceMedium.Novel)
        if (estimateFor?.sameAs(key) != true) {
            estimateFor = key
            estimateText = ReadingTimeEstimate.label(key.own, key.all, key.novel, key.unread)
        }
        return copy(timeLeft = estimateText)
    }

    // Details and cover

    private fun saveDetails(event: SeriesEvent.SaveTitleDetails) {
        val store = titleOverrides ?: return
        if (page.phase != SeriesPhase.Ready) return
        write { store.setDetails(series, event.title, event.rating, Clock.System.now().toEpochMilliseconds()) }
    }

    private fun setCover(event: SeriesEvent.SetCustomCover) {
        val covers = customCovers ?: return
        if (!page.inLibrary) return
        write {
            val outcome = covers.adopt(series, event.path)
            if (outcome is Outcome.Failure) {
                withContext(lane) {
                    page.message = UserMessage(ids.next(), outcome.error.message, isError = true)
                    publish()
                }
            }
        }
    }

    private fun coverPictureFailed() {
        page.message = UserMessage(ids.next(), "That picture could not be used as the cover.", isError = true)
        publish()
    }

    private fun resetCover() {
        val covers = customCovers ?: return
        write { covers.reset(series) }
    }

    /**
     * The state with the reader's own title and cover laid over the header, the banner and the panorama, and the sheet's starting
     * values. A title with neither keeps the header the page built.
     */
    private fun SeriesUiState.withLook(): SeriesUiState {
        val head = header ?: return this
        val picked = ownTitle
        val cover = ownCover?.let { ImageRef(url = it) }
        val ready = phase == SeriesPhase.Ready
        val details =
            if (titleOverrides != null && ready) {
                TitleDetails(
                    originalTitle = head.title,
                    title = picked?.title.orEmpty(),
                    rating = picked?.rating,
                    ratingChoices = TitleOverrides.ratingChoices(page.rules?.settings?.unrestrictedUnlocked == true, picked?.rating),
                )
            } else {
                null
            }
        val coverState = CustomCoverState(isCustom = cover != null, canReplace = customCovers != null && library.inLibrary)
        if (picked?.title == null && cover == null) return copy(details = details, customCover = coverState)
        return copy(
            header = head.copy(title = picked?.title ?: head.title, cover = cover ?: head.cover),
            banner = if (cover != null) banner?.copy(cover = cover) else banner,
            panorama = if (cover != null) panorama?.copy(cover = cover) else panorama,
            details = details,
            customCover = coverState,
        )
    }

    // Downloads

    private fun queueDownloads(ids: List<String>) {
        val queue = downloadQueue ?: return
        if (!page.canDownload) return
        val requests =
            page.downloadRequests(series, ids).filter {
                downloads[it.chapter.chapterId] == null ||
                    downloads[it.chapter.chapterId]?.status == DownloadStatus.Failed
            }
        if (requests.isEmpty()) return
        viewModelScope.launch { withContext(NonCancellable) { queue.download(requests) } }
    }

    private fun removeDownloads(ids: List<String>) {
        val queue = downloadQueue ?: return
        val chapters = ids.filter { it in downloads }.map { ChapterRef(series, it) }
        if (chapters.isEmpty()) return
        viewModelScope.launch { withContext(NonCancellable) { queue.delete(chapters) } }
    }

    /** The state with the downloads laid over the rows. A title with none keeps the list the page built. */
    private fun SeriesUiState.withDownloads(): SeriesUiState {
        val can = page.canDownload && downloadQueue != null
        if (downloads.isEmpty()) return copy(canDownload = can)
        val rows = chapters.rows.map { row -> downloads[row.id]?.let { row.copy(download = it) } ?: row }
        val done = downloads.values.count { it.status == DownloadStatus.Completed }
        return copy(chapters = chapters.copy(rows = rows), canDownload = can, downloadedCount = done)
    }

    // The databases are asked once per page, once the title is on screen, and only to learn whether they know it to be stalled.
    private var trackersAsked = false

    private fun askTrackers(state: SeriesUiState) {
        val lookup = metadata ?: return
        val header = state.header ?: return
        if (trackersAsked) return
        trackersAsked = true
        viewModelScope.launch(lane) {
            runDetached(onFailure = {}) {
                val found = (lookup.forSeries(listOf(header.title), header.medium == SourceMedium.Novel) as? Outcome.Success)?.value
                val status = found?.status?.let { parseMangaStatus(it) } ?: MangaStatus.Unknown
                val answeredAt = Clock.System.now().toEpochMilliseconds()
                if (status != MangaStatus.Unknown) {
                    page.trackerStatus = status
                    page.trackerAnsweredAtMillis = answeredAt
                    publish()
                }
                // Kept on a saved title's row, so its Library card says what this page says: a database that knows the title but
                // gives no status this reads clears the last word, and one that does not know the title leaves it.
                if (found != null) {
                    trackerStatuses?.let { store -> withContext(NonCancellable) { store.note(series, status, answeredAt) } }
                }
            }
        }
    }

    /** Builds the state on the lane and sets it on the main dispatcher, in order (design section 4). */
    private fun publish() {
        val next =
            page
                .toState()
                .withDownloads()
                .withStars()
                .withLook()
                .withTimeLeft()
        askTrackers(next)
        viewModelScope.launch {
            mutableState.value = next
            if (next.phase != SeriesPhase.Loading) endFirstLoad()
        }
    }

    private fun endFirstLoad() {
        firstLoad?.end()
        firstLoad = null
    }
}

// What the estimate was worked out from: the same lists, the same unread count and the same medium give the same line.
private class EstimateKey(
    val own: List<HistoryRecord>,
    val all: List<HistoryRecord>,
    val unread: Int,
    val novel: Boolean,
) {
    fun sameAs(other: EstimateKey): Boolean = own === other.own && all === other.all && unread == other.unread && novel == other.novel
}
