package moe.boundless.core.model.library

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.libraryStatus
import moe.boundless.core.model.parseMangaStatus

/**
 * What the series page hands over when the reader saves a title. The key is [series], exactly as the Flutter app keyed a
 * library item (`extensionId` and `mangaId`), so a backup record maps onto it one to one.
 */
public data class NewLibraryEntry(
    val series: SeriesRef,
    /** The source's name at the time, shown on source pills and kept so a title of a removed source still reads. */
    val sourceLabel: String,
    val title: String,
    /** The status text a card prints under the title. The Flutter app kept the source's raw status here. */
    val subtitle: String? = null,
    val coverUrl: String? = null,
    val imageHeaders: Map<String, String>? = null,
    val genres: List<String> = emptyList(),
    val contentRating: ContentRating? = null,
    /** The source's raw status text. */
    val status: String? = null,
    /** Which reader the title needs. Null while unknown, which the Type filter reads as comics. */
    val medium: SourceMedium? = null,
    /**
     * The chapter total the page was showing, or null when it had none yet. The first count is a quiet baseline and never
     * "new chapters" (design section 5.4 and ADR 0014), so passing the total of the list the reader is looking at is correct.
     */
    val knownChapterCount: Int? = null,
    /** Shelves to file the title in at once. Empty files it nowhere, which the Library tab shows as Uncategorized. */
    val categoryIds: Set<String> = emptySet(),
)

/**
 * One saved title with everything that is stored for it. The Library tab does not read this: it reads [LibraryRow]. This is
 * the shape of a backup record, of the importer's output and of the series page's "is it saved" question.
 */
public data class LibraryEntry(
    val series: SeriesRef,
    val sourceLabel: String,
    val title: String,
    val subtitle: String?,
    val coverUrl: String?,
    val imageHeaders: Map<String, String>?,
    val genres: List<String>,
    val contentRating: ContentRating?,
    val status: String?,
    val medium: SourceMedium?,
    /** The highest chapter total ever seen, or null before the first observation. Stored as -1 for none. */
    val knownChapterCount: Int?,
    /** Chapters that arrived since the reader last looked at the list. */
    val newChapterCount: Int,
    val pinned: Boolean,
    /** The tracker score on a 0 to 10 scale, or null. Stored as -1 for none. */
    val trackerScore: Double?,
    /** When the newest chapter was released, or null when no chapter carried a date. Stored as 0 for none. */
    val latestChapterAtEpochMillis: Long?,
    val addedAtEpochMillis: Long,
    /** The clock account sync compares. Passive refreshes (chapter counts, covers) never move it. */
    val updatedAtEpochMillis: Long,
    val categoryIds: Set<String>,
    /** When an update check last asked the source about this title, or null if it never did. Stored as 0 for none. */
    val lastCheckedAtEpochMillis: Long?,
)

/**
 * The part of a saved title a cover card or a list row draws, plus the columns the sorts and filters read. Maintained
 * counts ([readCount], [unreadCount], [lastReadAtEpochMillis], [progressPermille]) come from the row itself, so building a
 * page never counts read marks. Cover bytes are not here: a view holds the reference ([coverUrl], [coverHeaders]).
 */
public data class LibraryRow(
    val series: SeriesRef,
    val sourceLabel: String,
    val title: String,
    /** The lower case title: the key of the title sort and of the search. */
    val titleKey: String,
    val coverUrl: String?,
    val coverHeaders: Map<String, String>?,
    val contentRating: ContentRating?,
    /** The source's raw status text, read with [parseMangaStatus]. */
    val status: String?,
    val medium: SourceMedium?,
    val knownChapterCount: Int?,
    val newChapterCount: Int,
    val readCount: Int,
    val unreadCount: Int,
    /** How far along the reader is, 0 to 1000, or null while the total is not known. */
    val progressPermille: Int?,
    val pinned: Boolean,
    val trackerScore: Double?,
    val latestChapterAtEpochMillis: Long,
    val addedAtEpochMillis: Long,
    val lastReadAtEpochMillis: Long,
    /** The genre tags the source gave, which Parental Controls keywords are matched against. Empty on a light row. */
    val genres: List<String> = emptyList(),
    /** What a tracker or database last said about the title's publication, [MangaStatus.Unknown] when none has. */
    val trackerStatus: MangaStatus = MangaStatus.Unknown,
    /** When [trackerStatus] was said, or null when nothing has been. */
    val trackerStatusAtEpochMillis: Long? = null,
) {
    /**
     * The publication status for the badge and the status filter: the source's word unless a tracker knows the title is stalled,
     * the same word as its series page ([libraryStatus]).
     */
    public val mangaStatus: MangaStatus
        get() = libraryStatus(sourceStatus, trackerStatus, latestChapterAtEpochMillis, trackerStatusAtEpochMillis)

    /**
     * The source's own word, for a decision that rests on its chapter list being final (the total a tracker is sent, the automatic
     * Completed): a tracker's word that a work is complete does not say this source lists all of it.
     */
    public val sourceStatus: MangaStatus get() = parseMangaStatus(status)

    /** The id a list is keyed by: unique per title. */
    public val key: String get() = libraryKey(series)
}

/**
 * The stable id of a title in a list or a selection: `sourceId:mangaId`, the Flutter `LibraryItem.id`. Source ids never
 * contain a colon; a manga id may, so the split is on the first colon only.
 */
public fun libraryKey(series: SeriesRef): String = "${series.sourceId}:${series.mangaId}"

/** The title [key] names, or null for a text that is not a [libraryKey]. */
public fun seriesOfLibraryKey(key: String): SeriesRef? {
    val colon = key.indexOf(':')
    if (colon <= 0 || colon == key.length - 1) return null
    return SeriesRef(sourceId = key.substring(0, colon), mangaId = key.substring(colon + 1))
}

/** A source with saved titles, for the source filter pills. */
public data class LibrarySourceOption(
    val sourceId: String,
    val label: String,
    val titleCount: Int,
)
