package moe.boundless.feature.series.chapters

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.data.downloads.SavedTitle
import moe.boundless.data.downloads.savedTitle
import moe.boundless.data.library.LibraryRepository

/** What the page shows of a title when its source cannot be reached: the title, and the chapters saved on this device. */
internal class OfflineTitle(
    val manga: SourceManga,
    val chapters: List<SourceChapter>,
)

/**
 * The header this device can draw without the source: the library's copy of the title (its name, cover, genres and rating, which the
 * content rules read), else the name and cover the downloads kept. Null when it holds neither. The update check keeps the chapter list
 * of every saved title and never its details, so this is what lets a title it kept the chapters of open with no connection.
 */
internal suspend fun heldHeader(
    series: SeriesRef,
    downloads: DownloadStore?,
    library: LibraryRepository?,
): SourceManga? = headerOf(series, library?.get(series), downloads?.savedTitle(series))

/**
 * The title as this device holds it. The downloads give the chapters, the name and a cover; the library, when it saves the title, gives the
 * header's rest and the genres and the rating the content rules read. Null when no chapter is saved: then there is nothing to read without
 * the source, and the page fails as it always did. Nothing here asks the source.
 */
internal suspend fun offlineTitle(
    series: SeriesRef,
    downloads: DownloadStore?,
    library: LibraryRepository?,
): OfflineTitle? {
    val saved = downloads?.savedTitle(series) ?: return null
    val manga = headerOf(series, library?.get(series), saved) ?: return null
    return OfflineTitle(manga, saved.chapters)
}

private fun headerOf(
    series: SeriesRef,
    entry: LibraryEntry?,
    saved: SavedTitle?,
): SourceManga? {
    val title = entry?.title ?: saved?.title ?: return null
    return SourceManga(
        mangaId = series.mangaId,
        title = title,
        image = entry?.coverUrl ?: saved?.coverUrl,
        headers = entry?.imageHeaders,
        summary = null,
        tags = entry?.genres.orEmpty(),
        chapterCount = saved?.chapters?.size,
        completed = false,
        publisher = null,
        status = entry?.status,
        contentRating = entry?.contentRating,
        medium = entry?.medium?.takeIf { it != SourceMedium.Both },
        author = null,
        communityRating = null,
        volumesId = null,
    )
}
