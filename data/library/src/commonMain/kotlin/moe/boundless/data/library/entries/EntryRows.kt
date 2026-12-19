package moe.boundless.data.library.entries

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import migrations.LibraryEntryEntity
import moe.boundless.core.database.sql.LibraryEntryEntityQueries
import moe.boundless.core.database.sql.SelectUpdateCandidates
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.core.model.library.StoredNames
import moe.boundless.core.model.library.UpdateCandidate
import moe.boundless.core.model.parseMangaStatus
import moe.boundless.data.library.sql.SeriesStats
import moe.boundless.data.library.sql.toKnownTotal
import moe.boundless.data.library.sql.toStoredTotal

/** The two JSON columns of an entry. A text that does not parse reads as none, because a bad cell must not hide a title. */
internal object EntryJson {
    private val json = Json { ignoreUnknownKeys = true }
    private val headers = MapSerializer(String.serializer(), String.serializer())
    private val genres = ListSerializer(String.serializer())

    fun encodeHeaders(value: Map<String, String>?): String? = value?.let { json.encodeToString(headers, it) }

    fun decodeHeaders(text: String?): Map<String, String>? = text?.let { parse { json.decodeFromString(headers, it) } }

    fun encodeGenres(value: List<String>): String = json.encodeToString(genres, value)

    fun decodeGenres(text: String): List<String> = parse { json.decodeFromString(genres, text) } ?: emptyList()

    private inline fun <T> parse(block: () -> T): T? =
        try {
            block()
        } catch (malformed: IllegalArgumentException) {
            null
        }
}

/**
 * A stored row as the domain reads it. The three sentinels of design 7.1 become null (a total of -1, a score of -1, a time of
 * 0); a rating or a medium is read back from its lower case text, and a text this build does not know reads as null.
 */
internal fun LibraryEntryEntity.toEntry(shelves: Set<String>): LibraryEntry =
    LibraryEntry(
        series = SeriesRef(sourceId, mangaId),
        sourceLabel = sourceLabel,
        title = title,
        subtitle = subtitle,
        coverUrl = coverUrl,
        imageHeaders = EntryJson.decodeHeaders(imageHeadersJson),
        genres = EntryJson.decodeGenres(genresJson),
        contentRating = StoredNames.ratingOf(contentRating),
        status = status,
        medium = StoredNames.mediumOf(medium),
        knownChapterCount = knownChapterCount.toKnownTotal(),
        newChapterCount = newChapterCount.toInt(),
        pinned = pinned != 0L,
        trackerScore = trackerScore.takeIf { it >= 0.0 },
        latestChapterAtEpochMillis = latestChapterAtEpochMillis.takeIf { it > 0L },
        addedAtEpochMillis = addedAtEpochMillis,
        updatedAtEpochMillis = updatedAtEpochMillis,
        categoryIds = shelves,
        lastCheckedAtEpochMillis = lastCheckedAtEpochMillis.takeIf { it > 0L },
    )

/** Saves a title that was not saved before: the lower case title as the sort key, and the counts [stats] computed. */
internal fun LibraryEntryEntityQueries.insertNew(
    entry: NewLibraryEntry,
    stats: SeriesStats.Stats,
    now: Long,
) {
    insertEntry(
        sourceId = entry.series.sourceId,
        mangaId = entry.series.mangaId,
        sourceLabel = entry.sourceLabel,
        title = entry.title,
        titleKey = entry.title.lowercase(),
        subtitle = entry.subtitle,
        coverUrl = entry.coverUrl,
        imageHeadersJson = EntryJson.encodeHeaders(entry.imageHeaders),
        genresJson = EntryJson.encodeGenres(entry.genres),
        contentRating = StoredNames.of(entry.contentRating),
        status = entry.status,
        medium = StoredNames.of(entry.medium),
        knownChapterCount = entry.knownChapterCount.toStoredTotal(),
        newChapterCount = 0L,
        pinned = 0L,
        trackerScore = -1.0,
        latestChapterAtEpochMillis = 0L,
        addedAtEpochMillis = now,
        updatedAtEpochMillis = now,
        readCount = stats.readCount.toLong(),
        unreadCount = stats.unreadCount.toLong(),
        lastReadAtEpochMillis = stats.lastReadAtEpochMillis,
        progressPermille = stats.progressPermille?.toLong(),
        lastCheckedAtEpochMillis = 0L,
    )
}

/** An update candidate from its row and its shelves. The query decides `hasBeenOpened`: a chapter was read or opened. */
internal fun SelectUpdateCandidates.toCandidate(
    shelves: List<String>,
    hasChapterList: Boolean = true,
): UpdateCandidate =
    UpdateCandidate(
        series = SeriesRef(sourceId, mangaId),
        title = title,
        contentRating = StoredNames.ratingOf(contentRating),
        status = parseMangaStatus(status),
        knownChapterCount = knownChapterCount.toKnownTotal(),
        hasBeenOpened = hasBeenOpened,
        nextExpectedAtEpochMillis = nextExpectedAtEpochMillis,
        categoryIds = shelves,
        lastCheckedAtEpochMillis = lastCheckedAtEpochMillis,
        hasChapterList = hasChapterList,
    )
