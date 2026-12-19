package moe.boundless.data.testing

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibraryStats
import moe.boundless.core.model.library.NewLibraryEntry

/** A title to save, with sensible defaults, so a test names only what it cares about. */
public fun testNewEntry(
    mangaId: String = "m1",
    sourceId: String = "ext",
    title: String = "Title $mangaId",
    known: Int? = null,
    categoryIds: Set<String> = emptySet(),
    rating: ContentRating? = null,
    status: String? = null,
    medium: SourceMedium? = null,
): NewLibraryEntry =
    NewLibraryEntry(
        series = SeriesRef(sourceId, mangaId),
        sourceLabel = sourceId,
        title = title,
        coverUrl = "https://cdn.example.com/$mangaId.jpg",
        contentRating = rating,
        status = status,
        medium = medium,
        knownChapterCount = known,
        categoryIds = categoryIds,
    )

/** A Library row with defaults. The counts are derived from [known] and [read] the way the database derives them. */
public fun testLibraryRow(
    mangaId: String = "m1",
    sourceId: String = "ext",
    title: String = "Title $mangaId",
    known: Int? = null,
    read: Int = 0,
    newCount: Int = 0,
    pinned: Boolean = false,
    lastRead: Long = 0L,
    added: Long = 0L,
    rating: ContentRating? = null,
    status: String? = null,
    medium: SourceMedium? = null,
): LibraryRow =
    LibraryRow(
        series = SeriesRef(sourceId, mangaId),
        sourceLabel = sourceId,
        title = title,
        titleKey = title.lowercase(),
        coverUrl = "https://cdn.example.com/$mangaId.jpg",
        coverHeaders = null,
        contentRating = rating,
        status = status,
        medium = medium,
        knownChapterCount = known,
        newChapterCount = newCount,
        readCount = read,
        unreadCount = LibraryStats.unreadCount(known, read),
        progressPermille = LibraryStats.progressPermille(known, read, null),
        pinned = pinned,
        trackerScore = null,
        latestChapterAtEpochMillis = 0L,
        addedAtEpochMillis = added,
        lastReadAtEpochMillis = lastRead,
    )

/** A history row with defaults. */
public fun testHistoryRecord(
    mangaId: String = "m1",
    sourceId: String = "ext",
    chapterId: String = "c1",
    title: String = "Title $mangaId",
    number: Double? = 1.0,
    progress: Double = 0.5,
    at: Long = 1_000L,
    timeReadMs: Long = 0L,
    isNovel: Boolean = false,
    rating: ContentRating? = null,
): HistoryRecord =
    HistoryRecord(
        series = SeriesRef(sourceId, mangaId),
        chapterId = chapterId,
        sourceLabel = sourceId,
        title = title,
        chapterLabel = "Chapter $chapterId",
        chapterIndex = 0,
        chapterNumber = number,
        progressFraction = progress,
        timeReadMs = timeReadMs,
        isNovel = isNovel,
        timestampEpochMillis = at,
        updatedAtEpochMillis = at,
        coverUrl = null,
        contentRating = rating,
    )
