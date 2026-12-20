package moe.boundless.feature.series.chapters

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.TitlePhoto
import moe.boundless.core.model.effectiveStatus
import moe.boundless.core.model.parseMangaStatus
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesPerson
import moe.boundless.feature.series.SeriesPhoto
import moe.boundless.feature.series.SeriesRelated

/**
 * The top of the page from the details of a title. A field the source left out, or left blank, is null or empty. [medium] is
 * the title's own when it declares one, else the source's, which is what decides the reader a title needs. A [trackerStatus] that
 * says the title is stalled replaces a source's Ongoing (see [effectiveStatus]).
 */
internal fun SourceManga.toHeader(
    sourceId: String,
    sourceName: String,
    sourceMedium: SourceMedium,
    coverBlurred: Boolean,
    trackerStatus: MangaStatus = MangaStatus.Unknown,
    latestChapterAtMillis: Long? = null,
    nowMillis: Long = 0L,
): SeriesHeader {
    // Every picture of the title loads like its cover: from this source, with the cover's headers.
    fun picture(url: String?) = url?.takeIf { it.isNotBlank() }?.let { ImageRef(url = it, sourceId = sourceId, headers = headers) }
    return SeriesHeader(
        title = title,
        cover = image?.takeIf { it.isNotBlank() }?.let { ImageRef(url = it, sourceId = sourceId, headers = headers) },
        coverBlurred = coverBlurred,
        author = author?.ifBlank { null },
        synopsis = summary?.ifBlank { null },
        // A tag is a chip, so a repeat or a blank one is dropped.
        tags = tags.filter { it.isNotBlank() }.distinct(),
        status = effectiveStatus(parseMangaStatus(status, fallbackCompleted = completed), trackerStatus, latestChapterAtMillis, nowMillis),
        publisher = publisher?.ifBlank { null },
        rating = contentRating,
        communityRating = communityRating,
        sourceName = sourceName,
        medium = medium ?: sourceMedium,
        banner = picture(banner),
        year = year?.ifBlank { null },
        cast = cast.map { SeriesPerson(it.name, picture(it.image), it.role, it.feed) },
        photos = photos.mapNotNull { photo -> picture(photo.url)?.let { SeriesPhoto(it, photo.kind == TitlePhoto.Kind.Poster) } },
        related = related.map { SeriesRelated(it.mangaId, it.title, picture(it.image), it.year) },
        trailer = trailer,
    )
}
