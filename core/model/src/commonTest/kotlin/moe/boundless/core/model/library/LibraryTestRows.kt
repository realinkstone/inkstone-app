package moe.boundless.core.model.library

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium

/** A row with defaults, so a test names only what it cares about. */
internal fun row(
    id: String,
    title: String = "Title $id",
    source: String = "src",
    known: Int? = null,
    read: Int = 0,
    newCount: Int = 0,
    pinned: Boolean = false,
    score: Double? = null,
    added: Long = 0L,
    latest: Long = 0L,
    lastRead: Long = 0L,
    status: String? = null,
    medium: SourceMedium? = null,
    progress: Int? = null,
    rating: ContentRating? = null,
): LibraryRow =
    LibraryRow(
        series = SeriesRef(source, id),
        sourceLabel = source,
        title = title,
        titleKey = title.lowercase(),
        coverUrl = null,
        coverHeaders = null,
        contentRating = rating,
        status = status,
        medium = medium,
        knownChapterCount = known,
        newChapterCount = newCount,
        readCount = read,
        unreadCount = LibraryStats.unreadCount(known, read),
        progressPermille = progress ?: LibraryStats.progressPermille(known, read, null),
        pinned = pinned,
        trackerScore = score,
        latestChapterAtEpochMillis = latest,
        addedAtEpochMillis = added,
        lastReadAtEpochMillis = lastRead,
    )

internal fun List<LibraryRow>.ids(): List<String> = map { it.series.mangaId }
