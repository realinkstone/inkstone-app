package moe.boundless.feature.series.library

import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.library.NewLibraryEntry

/** The status a source with only a completed flag is saved with. It reads as the Completed status everywhere. */
internal const val COMPLETED_STATUS = "Completed"

/**
 * What the heart saves for a title (design section 5.4). The status is the source's raw text, or "Completed" when the source sent
 * only the flag, and it is also the line a card prints under the title, as in the Flutter app. The medium is the title's own,
 * else the source's. [knownChapterCount] is the count of the list the reader is looking at, before any filter, or null while
 * the page has no list yet; the first count is a quiet baseline, never news.
 */
internal fun SourceManga.toNewEntry(
    series: SeriesRef,
    source: InstalledSource,
    knownChapterCount: Int?,
): NewLibraryEntry {
    val rawStatus = status?.takeIf { it.isNotBlank() } ?: COMPLETED_STATUS.takeIf { completed }
    return NewLibraryEntry(
        series = series,
        sourceLabel = source.name,
        title = title,
        subtitle = rawStatus,
        coverUrl = image?.takeIf { it.isNotBlank() },
        imageHeaders = headers,
        genres = tags.filter { it.isNotBlank() }.distinct(),
        contentRating = contentRating,
        status = rawStatus,
        medium = medium ?: source.medium,
        knownChapterCount = knownChapterCount,
    )
}
