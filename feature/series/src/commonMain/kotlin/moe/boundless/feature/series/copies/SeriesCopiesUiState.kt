package moe.boundless.feature.series.copies

import moe.boundless.core.common.NavRequest
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef

/** What the copies of a title are asked for: the page's title, its name, and whether it is a novel (null when unknown). */
public data class SeriesCopiesRequest(
    val series: SeriesRef,
    val title: String,
    val novel: Boolean?,
)

/** Another source's copy of the title, for the Also Available From row. */
public data class SeriesCopy(
    val series: SeriesRef,
    val sourceName: String,
    val language: String?,
    val chapterCount: Int?,
    /** The copy's own title, which can differ in case or punctuation. */
    val title: String,
    /** The source is installed and switched on, so the copy opens. */
    val isAvailable: Boolean,
)

/** Which chapters the list shows. */
public enum class ChapterScope { ThisSource, AllSources }

/** One row of the All Sources chapter list. */
public data class MergedChapterRow(
    val id: String,
    val chapter: ChapterRef,
    val label: String,
    /** The number as text (12, 12.5), or null when the chapter has none. */
    val number: String?,
    val timeEpochMillis: Long?,
    val scanlator: String?,
    /** The source the row opens from. */
    val sourceName: String,
    /** The other sources that hold the same chapter. */
    val alsoOn: List<String>,
    /** Read on any source. */
    val read: Boolean,
    /** Only another source has it, not the page's own. */
    val elsewhere: Boolean,
)

public sealed interface SeriesCopiesDestination {
    public data class OpenSeries(
        val series: SeriesRef,
    ) : SeriesCopiesDestination

    public data class OpenChapter(
        val chapter: ChapterRef,
    ) : SeriesCopiesDestination
}

public data class SeriesCopiesUiState(
    val isLoaded: Boolean = false,
    /** Other sources holding the title, in the reader's source order. */
    val copies: List<SeriesCopy> = emptyList(),
    /** Asking other sources for the title right now. */
    val isFinding: Boolean = false,
    /** A find ran for this title in this session, so an empty row means nothing was found. */
    val found: Boolean = false,
    val scope: ChapterScope = ChapterScope.ThisSource,
    val rows: List<MergedChapterRow> = emptyList(),
    /** Copies whose chapter lists are still on their way. */
    val loadingLists: Int = 0,
    /** Copies whose chapter lists could not be read. */
    val failedLists: Int = 0,
    /** Chapters only other sources have. */
    val extraChapters: Int = 0,
    val navRequest: NavRequest<SeriesCopiesDestination>? = null,
    /** Copies whose chapters can merge with this page's: available and in the same language. */
    val mergeCopies: Int = 0,
) {
    /** Whether the All Sources switch is worth showing. */
    public val canMerge: Boolean get() = mergeCopies > 0
}

public sealed interface SeriesCopiesEvent {
    /** Ask every other source for the title. */
    public data object Find : SeriesCopiesEvent

    public data class SetScope(
        val scope: ChapterScope,
    ) : SeriesCopiesEvent

    public data class OpenCopy(
        val copy: SeriesCopy,
    ) : SeriesCopiesEvent

    public data class OpenRow(
        val row: MergedChapterRow,
    ) : SeriesCopiesEvent

    public data object NavHandled : SeriesCopiesEvent
}
