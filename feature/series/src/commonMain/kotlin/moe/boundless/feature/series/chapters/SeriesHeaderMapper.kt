package moe.boundless.feature.series.chapters

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.effectiveStatus
import moe.boundless.core.model.parseMangaStatus
import moe.boundless.feature.series.SeriesHeader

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
): SeriesHeader =
    SeriesHeader(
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
    )
