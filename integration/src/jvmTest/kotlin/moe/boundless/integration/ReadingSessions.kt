package moe.boundless.integration

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ReadingSession

/** A reader reporting its place in a chapter of [series], with the labels the series page would hand it. */
internal fun session(
    series: SeriesRef,
    chapterId: String,
    chapterNumber: Double?,
    progressFraction: Double = 0.4,
    title: String = series.mangaId.replaceFirstChar { it.uppercase() },
    chapterLabel: String = "Chapter ${chapterNumber?.toInt() ?: chapterId}",
    sourceAlwaysIncognito: Boolean = false,
    contentRating: ContentRating? = null,
): ReadingSession =
    ReadingSession(
        series = series,
        chapterId = chapterId,
        sourceLabel = "Flow Source",
        title = title,
        chapterLabel = chapterLabel,
        chapterIndex = 0,
        chapterNumber = chapterNumber,
        progressFraction = progressFraction,
        isNovel = false,
        coverUrl = "${FlowSource.CDN}/covers/${series.mangaId}.jpg",
        sourceAlwaysIncognito = sourceAlwaysIncognito,
        contentRating = contentRating,
    )
