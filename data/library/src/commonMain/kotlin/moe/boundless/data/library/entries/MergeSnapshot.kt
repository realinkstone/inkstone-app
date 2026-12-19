package moe.boundless.data.library.entries

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.StoredNames

/** What the newest merge replaced, written whole in the ledger row so an undo needs nothing else. */
@Serializable
internal class MergeSnapshot(
    val groups: List<MergedGroup>,
) {
    fun encode(): String = format.encodeToString(serializer(), this)

    companion object {
        private val format = Json { ignoreUnknownKeys = true }

        /** The snapshot a ledger row holds, or null for a text that does not parse: a bad row must not break the Library. */
        fun decode(text: String): MergeSnapshot? =
            try {
                format.decodeFromString(serializer(), text)
            } catch (malformed: IllegalArgumentException) {
                null
            }
    }
}

/** One merged book: the kept title as it was, each title that went in, and what the merge put on the kept title. */
@Serializable
internal class MergedGroup(
    val keeper: StoredEntry,
    val losers: List<MergedTitle>,
    /** The links the merge put on the kept title, which an undo takes off again. */
    val addedLinks: List<StoredLink>,
    /** The shelves the kept title gained. */
    val gainedShelves: List<String>,
    /** The tracker score the kept title took from a merged one, if it had none. */
    val adoptedScore: Double? = null,
)

/** A title that went into another, with the shelves and links it had. */
@Serializable
internal class MergedTitle(
    val entry: StoredEntry,
    val shelves: List<StoredShelf>,
    val links: List<StoredLink>,
    /** The release estimate the title had, which the merge deletes with it. Absent in an older ledger or when there was none. */
    val estimate: StoredEstimate? = null,
)

@Serializable
internal class StoredEstimate(
    val intervalMs: Long,
    val nextExpectedAt: Long,
    val sampleSize: Long,
    val confidence: String,
    val deviationMs: Long = 0,
    val habitualWeekday: Long = 0,
)

@Serializable
internal class StoredShelf(
    val categoryId: String,
    val position: Long? = null,
)

@Serializable
internal class StoredLink(
    val sourceId: String,
    val mangaId: String,
    val label: String,
    val position: Long,
)

/** A [LibraryEntry] as plain JSON fields. */
@Serializable
internal class StoredEntry(
    val sourceId: String,
    val mangaId: String,
    val sourceLabel: String,
    val title: String,
    val subtitle: String? = null,
    val coverUrl: String? = null,
    val imageHeaders: Map<String, String>? = null,
    val genres: List<String> = emptyList(),
    val contentRating: String? = null,
    val status: String? = null,
    val medium: String? = null,
    val knownChapterCount: Int? = null,
    val newChapterCount: Int = 0,
    val pinned: Boolean = false,
    val trackerScore: Double? = null,
    val latestChapterAt: Long? = null,
    val addedAt: Long = 0,
    val updatedAt: Long = 0,
    val categoryIds: List<String> = emptyList(),
    val lastCheckedAt: Long? = null,
) {
    fun series(): SeriesRef = SeriesRef(sourceId, mangaId)

    fun toEntry(): LibraryEntry =
        LibraryEntry(
            series = series(),
            sourceLabel = sourceLabel,
            title = title,
            subtitle = subtitle,
            coverUrl = coverUrl,
            imageHeaders = imageHeaders,
            genres = genres,
            contentRating = StoredNames.ratingOf(contentRating),
            status = status,
            medium = StoredNames.mediumOf(medium),
            knownChapterCount = knownChapterCount,
            newChapterCount = newChapterCount,
            pinned = pinned,
            trackerScore = trackerScore,
            latestChapterAtEpochMillis = latestChapterAt,
            addedAtEpochMillis = addedAt,
            updatedAtEpochMillis = updatedAt,
            categoryIds = categoryIds.toSet(),
            lastCheckedAtEpochMillis = lastCheckedAt,
        )

    companion object {
        fun of(entry: LibraryEntry): StoredEntry =
            StoredEntry(
                sourceId = entry.series.sourceId,
                mangaId = entry.series.mangaId,
                sourceLabel = entry.sourceLabel,
                title = entry.title,
                subtitle = entry.subtitle,
                coverUrl = entry.coverUrl,
                imageHeaders = entry.imageHeaders,
                genres = entry.genres,
                contentRating = StoredNames.of(entry.contentRating),
                status = entry.status,
                medium = StoredNames.of(entry.medium),
                knownChapterCount = entry.knownChapterCount,
                newChapterCount = entry.newChapterCount,
                pinned = entry.pinned,
                trackerScore = entry.trackerScore,
                latestChapterAt = entry.latestChapterAtEpochMillis,
                addedAt = entry.addedAtEpochMillis,
                updatedAt = entry.updatedAtEpochMillis,
                categoryIds = entry.categoryIds.toList(),
                lastCheckedAt = entry.lastCheckedAtEpochMillis,
            )
    }
}
