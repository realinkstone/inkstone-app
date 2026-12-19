package moe.boundless.feature.history.grouping

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterChoices
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.HistoryRemoval
import moe.boundless.core.model.library.HistorySettings
import moe.boundless.core.model.library.TitleOverrides
import moe.boundless.core.model.library.seriesOfLibraryKey
import moe.boundless.feature.history.HistoryDestination
import moe.boundless.feature.history.HistoryFacetCounts
import moe.boundless.feature.history.HistoryFilters
import moe.boundless.feature.history.HistoryPhase
import moe.boundless.feature.history.HistoryUiState
import moe.boundless.feature.history.HistoryUndo
import moe.boundless.feature.history.HistoryUndoKind

/** A removal the reader may still take back: the offer the state shows, and what to restore. */
internal class HeldRemoval(
    val offer: HistoryUndo,
    val removal: HistoryRemoval,
)

/**
 * Everything the History holder knows, in one place. It belongs to the holder's lane of one: the holder and its helpers touch it
 * from there and from nowhere else, so it needs no lock. [toState] builds the state a view sees; no list in it is changed after
 * it is published.
 */
internal class HistoryModel {
    // What the stores tell. Nothing is built until all of it has been read once.
    var settings: HistorySettings? = null

    /** The content rules already swapped to the Library surface's actions. */
    var libraryRules: ContentRules? = null
    var installed: List<InstalledSource>? = null

    /** The decision table of [libraryRules] over [installed]. */
    var gate: HistoryGate? = null
    var records: List<HistoryRecord>? = null
    var savedKeys: Set<String> = emptySet()

    /** The reader's own titles and covers, laid over the rows. */
    var titles: TitleOverrides = TitleOverrides()
    var covers: Map<String, String> = emptyMap()

    // The visit's choices.
    var search: String = ""
    var filters: HistoryFilters = HistoryFilters()
    val revealed: MutableSet<String> = HashSet()
    val expanded: MutableSet<String> = LinkedHashSet()

    // The last list built, and why there is none.
    var listing: HistoryListing? = null
    var error: ScreenError? = null

    // One shot things for the view.
    var held: HeldRemoval? = null
    var chapterChoices: ChapterChoices? = null
    var choiceSeries: SeriesRef? = null
    var message: UserMessage? = null
    var navRequest: NavRequest<HistoryDestination>? = null

    /** True once every store has answered, so a list can be built. */
    val inputsReady: Boolean get() = settings != null && gate != null && records != null

    /** The record the row named [key] shows, or null when no such row is listed. */
    fun shownRecord(key: String): HistoryRecord? = listing?.shown?.get(key)

    /**
     * The record to open for the title [key] names: the one its row shows, or for a title that is not listed any more (the rules
     * hid it since the tap) its furthest one, so that the open can say why it does not happen.
     */
    fun openRecord(key: String): HistoryRecord? {
        shownRecord(key)?.let { return it }
        val series = seriesOfLibraryKey(key) ?: return null
        return records.orEmpty().filter { it.series == series }.reduceOrNull { best, next -> if (isFurther(next, best)) next else best }
    }

    /** The record of one chapter of the title [key] names, listed or not: the other chapters of a row are records too. */
    fun recordOf(
        key: String,
        chapterId: String,
    ): HistoryRecord? {
        val series = seriesOfLibraryKey(key) ?: return null
        return records.orEmpty().firstOrNull { it.series == series && it.chapterId == chapterId }
    }

    /** The state a view sees. */
    fun toState(): HistoryUiState {
        val current = listing
        val read = settings ?: HistorySettings()
        val phase =
            when {
                error != null -> HistoryPhase.Failed
                current == null -> HistoryPhase.Loading
                else -> HistoryPhase.Ready
            }
        return HistoryUiState(
            phase = phase,
            sections = current?.sections.orEmpty(),
            titleCount = current?.titleCount ?: 0,
            sortOrder = read.sortOrder,
            groupByDate = read.groupByDate,
            openDownloadedWhenOffline = read.openDownloadedWhenOffline,
            search = search,
            filters = filters,
            sourcePills = current?.sourcePills.orEmpty(),
            facetCounts = current?.facetCounts ?: HistoryFacetCounts(),
            emptyReason = current?.emptyReason,
            undo = held?.offer,
            chapterChoices = chapterChoices,
            error = error,
            message = message,
            navRequest = navRequest,
        )
    }

    /** What a held removal is called in the state. */
    fun hold(
        id: Long,
        kind: HistoryUndoKind,
        removal: HistoryRemoval,
    ) {
        held = HeldRemoval(HistoryUndo(id, kind, removal.records.size), removal)
    }
}
