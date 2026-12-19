package moe.boundless.core.model

/** Which title in which installed source. The key of a series page and the argument of every route that opens one. */
public data class SeriesRef(
    val sourceId: String,
    val mangaId: String,
)

/** Which chapter of a [series]. What a reader will be opened with, and what the series page asks to open. */
public data class ChapterRef(
    val series: SeriesRef,
    val chapterId: String,
)
