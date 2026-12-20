package moe.boundless.feature.series.chapters

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.ChapterRange
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.ChapterChoices
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.core.model.panorama.CoverPanoramaSettings
import moe.boundless.core.model.series.SeriesPageSettings
import moe.boundless.core.preferences.ChapterListSettings
import moe.boundless.data.downloads.DownloadRequest
import moe.boundless.data.library.ReadState
import moe.boundless.feature.series.ChapterFilters
import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.ChapterSort
import moe.boundless.feature.series.DuplicatePrompt
import moe.boundless.feature.series.ResumeAction
import moe.boundless.feature.series.SeriesBanner
import moe.boundless.feature.series.SeriesDestination
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesLibraryState
import moe.boundless.feature.series.SeriesPanorama
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.TrackableChapter
import moe.boundless.feature.series.VolumesState
import moe.boundless.feature.series.library.toNewEntry

/**
 * Everything one series page knows, and the state built from it. It holds the raw answers (the details, the chapters in the
 * order the source gave, unique by id) and builds the rows only when asked, once per change, so a state that changes nothing
 * about the list hands out the same list again. Not thread safe: the state holder keeps it on one lane.
 */
internal class SeriesPage {
    var source: InstalledSource? = null
    var rules: ContentRules? = null
    var refreshing: Boolean = false
    var fillingDates: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            listCache = null
        }
    var message: UserMessage? = null
    var navRequest: NavRequest<SeriesDestination>? = null
    var synopsisExpanded: Boolean = false

    /** The Series Page settings, or null until they are read: the banner and the page a phone opens on. */
    var pageSettings: SeriesPageSettings? = null

    /** The Cover Panorama settings, or null until they are read, and the seed this title's drift starts from. */
    var panoramaSettings: CoverPanoramaSettings? = null
    var panoramaSeed: Int = 0

    /** The heart: whether the library holds this title, as its store last said, and whether a save or a removal is running. */
    var inLibrary: Boolean = false
    var libraryBusy: Boolean = false

    /** Whether a save asks first when the title is already saved from another source (the Library setting), and the open question. */
    var warnOnDuplicateAdd: Boolean = true
    var duplicate: DuplicatePrompt? = null

    /** The open question "Which chapter?", shown while the page is. */
    var chapterChoices: ChapterChoices? = null

    var phase: SeriesPhase = SeriesPhase.Loading
        private set

    /** What the databases say the title's status is, once they have answered, and when they did. */
    var trackerStatus: MangaStatus = MangaStatus.Unknown
    var trackerAnsweredAtMillis: Long = 0L
    private var details: SourceManga? = null
    private var chapters: List<SourceChapter>? = null
    private var chaptersLoading = false
    private var chaptersError: ScreenError? = null
    private var error: ScreenError? = null
    private var settings: ChapterListSettings? = null
    private var readState: ReadState? = null
    private var query = ""
    private var scanlator: String? = null
    private var language: String? = null
    private var revealed = false

    // The built list, kept until an input changes. [builtNovel] is what it was built for: the details can arrive after the list.
    private var built: BuiltChapters? = null
    private var builtValid = false
    private var builtNovel = false
    private var builtMedium: SourceMedium? = null
    private var listCache: ChapterListState? = null

    /** Details are held, whatever the content rules let the page show of them. */
    val hasDetails: Boolean get() = details != null
    val hasChapters: Boolean get() = chapters != null

    /** The chapter list failed, so the page offers a retry of it. */
    val hasChaptersError: Boolean get() = chaptersError != null

    /** False for a novel. A title's own medium wins, so a source that declares both decides per title. */
    val canSort: Boolean get() = !isNovel

    val isReady: Boolean get() = phase == SeriesPhase.Ready

    /** The Continue button, while the page shows its list. */
    val resume: ResumeAction? get() = if (isReady) built()?.resume else null

    private val medium: SourceMedium? get() = details?.medium ?: source?.medium

    private val isNovel: Boolean get() = medium == SourceMedium.Novel

    private val coverBlurred: Boolean get() = !revealed && details?.let { action(it) } == ContentAction.Blur

    fun hasChapter(id: String): Boolean = chapters?.any { it.id == id } == true

    /** The ids of the chapters the source listed, in its order and unique. */
    fun chapterIds(): List<String> = chapters.orEmpty().map { it.id }

    /** The download requests for [ids], in reading order, named for the queue. Empty before the list and the details are held. */
    fun downloadRequests(
        series: SeriesRef,
        ids: Collection<String>,
    ): List<DownloadRequest> {
        val title = details?.title ?: return emptyList()
        val cover = details?.image
        val wanted = ids.toSet()
        return chapters.orEmpty().filter { it.id in wanted }.sortedBy { it.number }.mapIndexed { index, chapter ->
            DownloadRequest(ChapterRef(series, chapter.id), title, chapter.labelAt(index), cover)
        }
    }

    /** Every listed chapter with its number and whether it is read, whatever the filters hide. */
    private fun trackable(): List<TrackableChapter> =
        trackableMemo.of(chapters, readState?.readChapterIds) {
            val read = readState?.readChapterIds.orEmpty()
            chapters.orEmpty().map { TrackableChapter(it.id, it.number, it.id in read) }
        }

    // The last answer of a step that walks every chapter, kept while the things it reads are the same objects.
    private class Memo<T> {
        private var inputs: Array<out Any?>? = null
        private var value: Any? = null

        @Suppress("UNCHECKED_CAST")
        fun of(
            vararg next: Any?,
            build: () -> T,
        ): T {
            val held = inputs
            if (held != null && held.size == next.size &&
                next.indices.all { held[it] === next[it] || ((held[it] is String || held[it] is Boolean) && held[it] == next[it]) }
            ) {
                return value as T
            }
            return build().also {
                inputs = next
                value = it
            }
        }
    }

    private val trackableMemo = Memo<List<TrackableChapter>>()
    private val volumesMemo = Memo<VolumesState?>()

    /** The ids of the chapters not marked read, in reading order. */
    fun unreadIds(): List<String> {
        val read = readState?.readChapterIds.orEmpty()
        return chapters
            .orEmpty()
            .sortedBy { it.number }
            .map { it.id }
            .filter { it !in read }
    }

    /** Whether the title's chapters can be downloaded: a comic saves its pages, a novel its text. */
    val canDownload: Boolean get() = isReady

    /** [chapterId] and every chapter before it in reading order, or null when the list does not hold it. */
    fun idsThrough(chapterId: String): List<String>? = chapters?.let { ChapterRange.idsThrough(it, chapterId) }

    /** What the heart saves, or null while the page cannot offer the title: not shown ready, or the source unknown. */
    fun entryToSave(series: SeriesRef): NewLibraryEntry? {
        val held = details ?: return null
        val from = source ?: return null
        if (!isReady) return null
        return held.toNewEntry(series, from, knownChapterCount = chapters?.size)
    }

    /** The question for a Continue that could not name a chapter, or null when it can. */
    fun resumeQuestion(): ChapterChoices? {
        val undecided = (if (isReady) built() else null)?.undecided ?: return null
        val list = chapters ?: return null
        return chapterChoices(details?.title ?: return null, undecided, list)
    }

    // Loading

    /** A first load: nothing fetched is kept. */
    fun beginFirst() {
        resetData()
        chaptersLoading = true
    }

    /** A pull to refresh over what is shown. */
    fun beginRefresh() {
        refreshing = true
    }

    /** A retry of the chapter list alone. */
    fun beginChapters() {
        chaptersLoading = true
        chaptersError = null
        listCache = null
    }

    /** The source cannot be opened: nothing fetched is kept or shown. */
    fun showUnavailable() {
        resetData()
        phase = SeriesPhase.SourceUnavailable
    }

    fun detailsLoaded(loaded: SourceManga) {
        details = loaded
        error = null
        // A title that no longer has volumes drops back to its chapters.
        if (loaded.volumesId == null) dropVolumes()
        regate()
    }

    // The volumes edition

    /** The id of the volumes edition, from the details, or null when the title has none. */
    val volumesId: String? get() = details?.volumesId

    /** The Volumes side of the switch is chosen. Only a title with volumes can have it. */
    var showVolumes: Boolean = false
        private set
    private var volumes: List<SourceChapter>? = null
    private var volumesLoading = false
    private var volumesFailed = false
    private var volumesRead: ReadState? = null

    val hasVolumes: Boolean get() = volumes != null

    fun setShowVolumes(show: Boolean): Boolean {
        val next = show && volumesId != null
        if (next == showVolumes) return false
        showVolumes = next
        return true
    }

    fun volumesStarted() {
        volumesLoading = true
        volumesFailed = false
    }

    fun volumesLoaded(list: List<SourceChapter>) {
        volumes = list.distinctBy { it.id }
        volumesLoading = false
        volumesFailed = false
    }

    fun volumesFailed() {
        volumesLoading = false
        volumesFailed = true
    }

    fun updateVolumesRead(value: ReadState) {
        volumesRead = value
    }

    fun hasVolume(id: String): Boolean = volumes?.any { it.id == id } == true

    private fun dropVolumes() {
        showVolumes = false
        volumes = null
        volumesLoading = false
        volumesFailed = false
    }

    private fun volumesState(): VolumesState? =
        volumesMemo.of(volumesId, volumes, settings, volumesRead, showVolumes, volumesLoading, volumesFailed) { buildVolumesState() }

    private fun buildVolumesState(): VolumesState? {
        if (volumesId == null) return null
        val list = volumes
        val saved = settings
        val read = volumesRead
        val rows =
            if (list == null || saved == null || read == null) {
                emptyList()
            } else {
                buildChapters(
                    ChapterListInput(
                        chapters = list,
                        isNovel = false,
                        readIds = read.readChapterIds,
                        inProgress = read.inProgress,
                        anchor = null,
                        hideRead = false,
                        mergeDuplicates = false,
                        newestFirst = saved.newestFirst,
                        query = "",
                        scanlator = null,
                    ),
                ).rows
            }
        return VolumesState(
            isShowing = showVolumes,
            rows = rows,
            total = list?.size ?: 0,
            isLoading = volumesLoading || (list != null && (saved == null || read == null)),
            failed = volumesFailed && list == null,
        )
    }

    /** The details failed and none are kept. */
    fun failed(failure: ScreenError) {
        phase = SeriesPhase.Failed
        error = failure
        chaptersLoading = false
        listCache = null
    }

    fun chaptersLoaded(fresh: List<SourceChapter>) {
        chapters = keepKnownTimes(fresh.distinctBy { it.id }, chapters)
        chaptersLoading = false
        chaptersError = null
        invalidateRows()
    }

    fun chaptersFailed(failure: ScreenError) {
        chaptersError = failure
        chaptersLoading = false
        listCache = null
    }

    /** Applies release dates by chapter id. False when no chapter changed. */
    fun mergeDates(times: Map<String, Long>): Boolean {
        val updated = chapters?.let { withDates(it, times) } ?: return false
        chapters = updated
        invalidateRows()
        return true
    }

    /**
     * Applies the content rules to the held details: a hidden title is blocked and shows nothing, and it shows again the
     * moment the rules let it. No request. True when the phase changed.
     */
    fun regate(): Boolean {
        val held = details ?: return false
        if (phase != SeriesPhase.Loading && phase != SeriesPhase.Ready && phase != SeriesPhase.Blocked) return false
        val next = if (action(held) == ContentAction.Hide) SeriesPhase.Blocked else SeriesPhase.Ready
        if (next == phase) return false
        phase = next
        if (next != SeriesPhase.Ready) chapterChoices = null
        return true
    }

    // Inputs of the list

    fun updateSettings(value: ChapterListSettings) {
        settings = value
        invalidateRows()
    }

    fun updateReadState(value: ReadState) {
        readState = value
        invalidateRows()
    }

    /** The search text as the view typed it. False when it is the text already held. */
    fun setQuery(text: String): Boolean {
        if (text == query) return false
        query = text
        invalidateRows()
        return true
    }

    /** One group, or null for all of them. False when that is already the choice. */
    fun setScanlator(group: String?): Boolean {
        val next = group?.trim()?.ifEmpty { null }
        if (next == scanlator) return false
        scanlator = next
        invalidateRows()
        return true
    }

    /** One language, or null for all of them. False when that is already the choice. */
    fun setLanguage(next: String?): Boolean {
        if (next == language) return false
        language = next
        invalidateRows()
        return true
    }

    /** Empties the search, the group and the language. The saved switches are not the page's to touch. False when all were empty. */
    fun clearFilters(): Boolean {
        if (query.isEmpty() && scanlator == null && language == null) return false
        query = ""
        scanlator = null
        language = null
        invalidateRows()
        return true
    }

    /** Shows a blurred cover for the rest of the screen. False when it was not blurred. */
    fun reveal(): Boolean {
        if (!coverBlurred) return false
        revealed = true
        return true
    }

    fun clearMessage(id: Long): Boolean {
        if (message?.id != id) return false
        message = null
        return true
    }

    fun clearNavRequest(id: Long): Boolean {
        if (navRequest?.id != id) return false
        navRequest = null
        return true
    }

    // The state

    fun toState(): SeriesUiState {
        val ready = phase == SeriesPhase.Ready
        return SeriesUiState(
            phase = phase,
            header = if (ready) header() else null,
            synopsisExpanded = synopsisExpanded,
            tapToExpandInfo = pageSettings?.tapToExpandInfo ?: true,
            banner = if (ready && !panoramaOn()) banner() else null,
            panorama = if (ready) panorama() else null,
            openPane = pageSettings?.initialPane,
            chapters = if (ready) listState() else ChapterListState(isLoading = phase == SeriesPhase.Loading),
            volumes = if (ready) volumesState() else null,
            trackableChapters = if (ready) trackable() else emptyList(),
            filters = filters(),
            resume = resume,
            library = SeriesLibraryState(inLibrary = inLibrary, isBusy = libraryBusy),
            chapterChoices = if (ready) chapterChoices else null,
            duplicate = duplicate,
            isRefreshing = refreshing,
            error = error,
            message = message,
            navRequest = navRequest,
        )
    }

    private fun panoramaOn(): Boolean = panoramaSettings?.enabled == true && panorama() != null

    /** The cover as a panorama: only when the reader turned it on, there is a cover and the content rules show it as a poster. */
    private fun panorama(): SeriesPanorama? {
        val settings = panoramaSettings?.takeIf { it.enabled } ?: return null
        val held = details ?: return null
        if (action(held) != ContentAction.Show) return null
        val cover = header()?.cover ?: return null
        return SeriesPanorama(cover, settings.look, settings.motion, settings.speed, panoramaSeed)
    }

    /** The cover as a banner: only when the reader turned it on, there is a cover and the content rules show it as a poster. */
    private fun banner(): SeriesBanner? {
        val settings = pageSettings?.takeIf { it.bannerEnabled } ?: return null
        val held = details ?: return null
        if (action(held) != ContentAction.Show) return null
        val cover = header()?.cover ?: return null
        return SeriesBanner(cover, settings.bannerLook, settings.bannerRange, settings.bannerScrollsWithContent)
    }

    private fun header(): SeriesHeader? {
        val held = details ?: return null
        val from = source ?: return null
        val latest = chapters?.mapNotNull { it.timeEpochMillis }?.maxOrNull()
        return held.toHeader(from.id, from.name, from.medium, coverBlurred, trackerStatus, latest, trackerAnsweredAtMillis)
    }

    private fun filters(): ChapterFilters {
        val saved = settings ?: ChapterListSettings()
        return ChapterFilters(
            query = query,
            scanlator = scanlator,
            language = language,
            hideRead = saved.hideRead,
            mergeDuplicates = saved.mergeDuplicates,
            sort = if (saved.newestFirst) ChapterSort.NewestFirst else ChapterSort.OldestFirst,
            grid = saved.grid,
        )
    }

    private fun listState(): ChapterListState {
        val list = built()
        listCache?.let { return it }
        val state =
            if (list == null) {
                // The rows wait for the list and for the two stores that decide them, so a saved switch never flashes.
                ChapterListState(isLoading = chaptersLoading || chapters != null, canSort = canSort, error = chaptersError)
            } else {
                ChapterListState(
                    rows = list.rows,
                    total = list.total,
                    isLoading = chaptersLoading,
                    isFillingDates = fillingDates,
                    scanlators = list.scanlators,
                    languages = list.languages,
                    hasDuplicates = list.hasDuplicates,
                    canSort = list.canSort,
                    seasons = list.seasons,
                    error = chaptersError,
                )
            }
        listCache = state
        return state
    }

    private fun built(): BuiltChapters? {
        val novel = isNovel
        val kind = medium
        if (builtValid && novel == builtNovel && kind == builtMedium) return built
        val list = chapters
        val saved = settings
        val read = readState
        built =
            if (list == null || saved == null || read == null) {
                null
            } else {
                buildChapters(
                    ChapterListInput(
                        chapters = list,
                        isNovel = novel,
                        readIds = read.readChapterIds,
                        inProgress = read.inProgress,
                        anchor = read.anchor,
                        hideRead = saved.hideRead,
                        mergeDuplicates = saved.mergeDuplicates,
                        newestFirst = saved.newestFirst,
                        query = query,
                        scanlator = scanlator,
                        language = language,
                        isVideo = kind == SourceMedium.Video,
                    ),
                )
            }
        builtNovel = novel
        builtMedium = kind
        builtValid = true
        listCache = null
        return built
    }

    private fun invalidateRows() {
        builtValid = false
        listCache = null
    }

    private fun resetData() {
        details = null
        chapters = null
        chaptersLoading = false
        chaptersError = null
        error = null
        refreshing = false
        fillingDates = false
        chapterChoices = null
        phase = SeriesPhase.Loading
        invalidateRows()
    }

    private fun action(held: SourceManga): ContentAction {
        val rules = rules
        val source = source
        return if (rules == null || source == null) {
            ContentAction.Show
        } else {
            rules.actionFor(SeriesRef(source.id, held.mangaId), source, held.contentRating, held.tags)
        }
    }
}
