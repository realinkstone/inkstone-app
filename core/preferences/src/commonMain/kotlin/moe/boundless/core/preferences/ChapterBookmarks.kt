package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterStars

/**
 * The chapters the reader starred, as one document the series page, the Library filter and the backup all read, so a star made in
 * one shows in the others at once. The document keeps the Flutter key `chapter_bookmarks_store_v1` and its shape, so a backup
 * imports as it is.
 */
public interface ChapterBookmarks {
    /** The stars now and after every change. Only a real change is published. */
    public val stars: Flow<ChapterStars>

    /** Applies [change] to the stored stars atomically. A change that returns its input writes nothing. */
    public suspend fun update(change: (ChapterStars) -> ChapterStars)
}

/** The ids of the starred chapters of [series] now and after every change. */
public fun ChapterBookmarks.observe(series: SeriesRef): Flow<Set<String>> = stars.map { it.starredIn(series) }.distinctUntilChanged()

/** Stars or unstars [chapterIds] of [series] at [now]. */
public suspend fun ChapterBookmarks.setStarred(
    series: SeriesRef,
    chapterIds: Collection<String>,
    starred: Boolean,
    now: Long,
) {
    update { it.setStarred(series, chapterIds, starred, now) }
}
