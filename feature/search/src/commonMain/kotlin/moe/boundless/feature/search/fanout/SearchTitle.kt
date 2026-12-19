package moe.boundless.feature.search.fanout

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.parseMangaStatus
import moe.boundless.feature.search.SearchResultCard

/**
 * What the holder keeps of a title a source returned, after the query matched it. A card needs none of the synopsis or author, so
 * they are let go, and the cards can still be drawn again when the content rules change. The [tags] stay, as the list the source
 * gave, for Parental Controls keywords.
 */
internal class SearchTitle(
    val id: String,
    val title: String,
    val coverUrl: String?,
    val coverHeaders: Map<String, String>?,
    val rating: ContentRating?,
    val statusText: String?,
    val completed: Boolean,
    val chapterCount: Int?,
    val tags: List<String>,
)

/** The slim record of this title. */
internal fun SourceManga.toSearchTitle(): SearchTitle =
    SearchTitle(
        id = mangaId,
        title = title,
        coverUrl = image,
        coverHeaders = headers,
        rating = contentRating,
        statusText = status,
        completed = completed,
        chapterCount = chapterCount,
        tags = tags,
    )

/** The card of this title in source [sourceId]. A cover address that is blank is no cover. */
internal fun SearchTitle.toCard(
    sourceId: String,
    blurred: Boolean,
): SearchResultCard =
    SearchResultCard(
        mangaId = id,
        title = title,
        cover = coverUrl?.takeIf { it.isNotBlank() }?.let { ImageRef(url = it, sourceId = sourceId, headers = coverHeaders) },
        coverBlurred = blurred,
        chapterCount = chapterCount,
        status = parseMangaStatus(statusText, fallbackCompleted = completed),
        rating = rating,
    )

/** The key a title is revealed by: the same as the Library's, so it is unique across sources. */
internal fun revealKey(
    sourceId: String,
    mangaId: String,
): String = "$sourceId:$mangaId"
