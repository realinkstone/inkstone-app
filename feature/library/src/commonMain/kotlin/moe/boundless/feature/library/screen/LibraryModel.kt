package moe.boundless.feature.library.screen

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategorySummary
import moe.boundless.core.model.library.ChapterChoices
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.core.model.library.TitleOverrides
import moe.boundless.feature.library.ContinueCard
import moe.boundless.feature.library.LibraryBulkProgress
import moe.boundless.feature.library.LibraryCard
import moe.boundless.feature.library.LibraryDestination
import moe.boundless.feature.library.LibraryDetails
import moe.boundless.feature.library.LibraryHealth
import moe.boundless.feature.library.LibraryLook
import moe.boundless.feature.library.LibraryNarrowing
import moe.boundless.feature.library.LibraryPaging
import moe.boundless.feature.library.LibraryPhase
import moe.boundless.feature.library.LibrarySelection
import moe.boundless.feature.library.LibrarySourcePill
import moe.boundless.feature.library.LibraryTab
import moe.boundless.feature.library.LibraryUiState
import moe.boundless.feature.library.MissingSource

/**
 * Everything the Library holder knows, in one place. It belongs to the holder's lane of one: the holder, the page loader, the
 * bulk actions and the opener all touch it from there and from nowhere else, so it needs no lock. [toState] builds the state
 * a view sees; no list in it is changed after it is published.
 */
internal class LibraryModel(
    /** The shuffle seed, drawn once when the screen opens. */
    val seed: Long,
) {
    // What the holder is told by the stores. Nothing loads until all of it has been read once.
    var settings: LibrarySettings? = null
    var rules: ContentRules = ContentRules()
    var rulesRead = false
    var installed: List<InstalledSource> = emptyList()
    var installedRead = false
    var gate: LibraryGate = LibraryGate.of(rules, emptyList())
    var summaries: List<CategorySummary>? = null
    var uncategorized = 0
    var total = 0

    // The rail, rebuilt when the shelves or the All tab switch change.
    var tabs: List<LibraryTab> = emptyList()
    var selectedTab: String = LibraryUiState.ALL_TAB_ID

    // What the reader narrowed to for this visit. The Type filter is a saved setting and lives in [settings].
    var progress: LibraryProgressFilter = LibraryProgressFilter.All
    var sourceIds: Set<String> = emptySet()
    var statuses: Set<MangaStatus> = emptySet()
    var bookmarkedOnly: Boolean = false
    var search: String = ""

    // For the screen only.
    val revealed: MutableSet<String> = HashSet()
    var selection: LibrarySelection = LibrarySelection()
    var chapterChoices: ChapterChoices? = null

    // The reader's own titles and covers, laid over the cards when the state is built, and the Edit Details sheet.
    var titles: TitleOverrides = TitleOverrides()
    var covers: Map<String, String> = emptyMap()
    var details: LibraryDetails? = null
    var choiceSeries: SeriesRef? = null
    var message: UserMessage? = null
    var navRequest: NavRequest<LibraryDestination>? = null
    var bulk: LibraryBulkProgress? = null
    var isRefreshing: Boolean = false
    var update: LibraryUpdateProgress = LibraryUpdateProgress.Idle

    // What the pages loaded.
    var phase: LibraryPhase = LibraryPhase.Loading
    var everLoaded: Boolean = false

    /** The first titles of each other chip, for the neighbours of a sideways swipe. */
    var previews: Map<LibraryProgressFilter, List<LibraryCard>> = emptyMap()

    /** The query the previews were read for, with the progress left open, so a preview is only reused for the same titles. */
    var previewBase: LibraryQuery? = null
    var cards: List<LibraryCard> = emptyList()
    var continueReading: List<ContinueCard> = emptyList()
    var pills: List<LibrarySourcePill> = emptyList()
    var cursor: LibraryCursor? = null

    /** A last page has been read, so an empty list is empty for a reason. */
    var exhausted: Boolean = false
    var loadingMore: Boolean = false
    var error: ScreenError? = null
    var pagingError: ScreenError? = null

    // What the loaded prefix was made with, to tell a restart from a refresh.
    var begun: Boolean = false
    var loadedQuery: LibraryQuery? = null
    var loadedGate: LibraryGate? = null
    var loadedContinue: Boolean = false

    /** True once the stores have all answered. */
    val inputsReady: Boolean get() = settings != null && rulesRead && installedRead && summaries != null

    /** The narrowing as the state shows it. */
    fun narrowing(): LibraryNarrowing =
        LibraryNarrowing(progress, sourceIds, statuses, settings?.contentType ?: LibraryContentType.All, bookmarkedOnly, search)

    /** The shelf the selected tab shows, or null on All and Uncategorized. */
    fun shelf(): Category? = summaries?.firstOrNull { it.category.id == selectedTab }?.category

    /** What the selected tab asks the pages for. Only valid once [inputsReady]. */
    fun query(): LibraryQuery = LibraryQueries.query(selectedTab, shelf(), settings ?: LibrarySettings(), narrowing(), seed, titles)

    /** The Continue row shows on the All tab while it is switched on and nothing narrows the list. */
    fun continueShown(): Boolean =
        settings?.showContinueRail == true && selectedTab == LibraryUiState.ALL_TAB_ID && !narrowing().isNarrowing

    /** Rebuilds the rail and moves the selection to the first tab when the rail no longer offers the selected one. */
    fun refreshTabs() {
        val read = settings ?: return
        tabs = LibraryRail.tabs(summaries.orEmpty(), uncategorized, total, read.showAllTab)
        selectedTab = LibraryRail.resolve(selectedTab, tabs)
    }

    /** Shows the cover of [key] for the screen. False, and nothing changes, when no card or Continue card of it is blurred. */
    fun reveal(key: String): Boolean {
        if (cards.none { it.key == key && it.coverBlurred } && continueReading.none { it.key == key && it.coverBlurred }) return false
        revealed += key
        cards = cards.map { if (it.key == key) it.copy(coverBlurred = false) else it }
        continueReading = continueReading.map { if (it.key == key) it.copy(coverBlurred = false) else it }
        return true
    }

    /** The unpinned cards held, which is how long a refreshed prefix must be. */
    fun unpinnedHeld(): Int = cards.count { !it.pinned }

    /**
     * The sources with saved titles that are not installed (the Local source is built in and never missing), as the banner offers
     * them. Null before the installed list has been read, when none is missing, or when the reader dismissed this very set.
     */
    fun health(): LibraryHealth? {
        if (!installedRead) return null
        val here = installed.mapTo(HashSet()) { it.id }
        val missing = pills.filter { it.sourceId !in here && it.sourceId != LOCAL_SOURCE_ID }
        if (missing.isEmpty()) return null
        val key = missing.map { it.sourceId }.sorted().joinToString(",")
        if (key == settings?.dismissedHealthKey) return null
        return LibraryHealth(missing.sumOf { it.titleCount }, missing.map { MissingSource(it.sourceId, it.label, it.titleCount) }, key)
    }

    /** The state a view sees. */
    fun toState(): LibraryUiState {
        val read = settings ?: LibrarySettings()
        val narrowing = narrowing()
        val reason =
            if (exhausted && cards.isEmpty() && error == null && !loadingMore && phase == LibraryPhase.Ready) {
                LibraryRail.emptyReason(total, tabs.firstOrNull { it.id == selectedTab }, narrowing)
            } else {
                null
            }
        return LibraryUiState(
            phase = phase,
            tabs = tabs,
            selectedTabId = selectedTab,
            sort = LibraryQueries.sortInForce(shelf(), read.sort),
            look =
                LibraryLook(
                    displayMode = read.displayMode,
                    density = read.density,
                    badges = read.badges,
                    progressReadout = read.progressReadout,
                    progressStyle = read.progressStyle,
                    showExtraCardInfo = read.showExtraCardInfo,
                    continueRailStyle = read.continueRailStyle,
                    showFilterChips = read.showFilterChips,
                    showContinueRail = read.showContinueRail,
                ),
            narrowing = narrowing,
            sourcePills = pills,
            cards = cards,
            paging = LibraryPaging(hasMore = cursor != null, isLoadingMore = loadingMore, error = pagingError),
            totalTitles = total,
            continueReading = continueReading,
            previews = previews,
            selection = selection,
            update = update,
            bulk = bulk,
            emptyReason = reason,
            error = error,
            chapterChoices = chapterChoices,
            details = details,
            message = message,
            navRequest = navRequest,
            health = health(),
            isRefreshing = isRefreshing,
        )
    }

    private companion object {
        const val LOCAL_SOURCE_ID = "local"
    }
}
