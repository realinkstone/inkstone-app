package moe.boundless.data.backup.format

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.StoredNames

/**
 * Maps the records of a payload with the strictness of the Dart `fromJson` of each (backup 3.3): a required text that is
 * missing or of another type, or any field of a type Dart's cast refuses, makes the record unreadable and the pass skips
 * it. Optional fields take Dart's defaults. Every function throws only [RecordProblem].
 */
internal class RecordMapper(
    private val time: LocalTime,
) {
    fun library(element: JsonElement): BackupLibraryRecord {
        val f = fieldsOf(element)
        val extensionId = f.text("extensionId")
        val mangaId = f.text("mangaId")
        val sourceLabel = f.text("sourceLabel")
        val title = f.text("title")
        val subtitle = f.textOrNull("subtitle")
        val coverUrl = f.textOrNull("coverUrl")
        val imageHeaders = f.textMapOrNull("imageHeaders")
        val genres = f.strictTextList("genres")
        val contentRating = ratingOf(f.textOrNull("contentRating"))
        val status = f.textOrNull("status")
        val knownChapterCount = f.intOrNull("knownChapterCount")
        val newChapterCount = f.intOrNull("newChapterCount") ?: 0
        // Integer ids from before categories were uuids are dropped, as Dart drops them.
        val categoryIds = f.looseTextList("categoryIds")
        val pinned = f.boolOrNull("pinned") ?: false
        val linkedSources = f.arrayOrNull("linkedSources")
        linkedSources?.forEach { checkLinkedSource(it) }
        val trackerScore = f.doubleOrNull("trackerScore")
        val latestChapterAt = time.parse(f.textOrNull("latestChapterAt"))
        f.textOrNull("originalCoverUrl")
        f.boolOrNull("hasCustomCover")
        val addedAt = time.parse(f.textOrNull("addedAt"))
        val updatedAt = time.parse(f.textOrNull("updatedAt"))
        val now = time.now()
        val entry =
            LibraryEntry(
                series = SeriesRef(sourceId = extensionId, mangaId = mangaId),
                sourceLabel = sourceLabel,
                title = title,
                subtitle = subtitle,
                coverUrl = coverUrl,
                imageHeaders = imageHeaders,
                genres = genres,
                contentRating = contentRating,
                status = status,
                medium = null,
                knownChapterCount = knownChapterCount,
                newChapterCount = newChapterCount,
                pinned = pinned,
                trackerScore = trackerScore,
                latestChapterAtEpochMillis = latestChapterAt,
                addedAtEpochMillis = addedAt ?: now,
                updatedAtEpochMillis = updatedAt ?: addedAt ?: now,
                categoryIds = LinkedHashSet(categoryIds),
                lastCheckedAtEpochMillis = null,
            )
        return BackupLibraryRecord(entry = entry, linkedSourcesJson = linkedSources?.takeIf { it.isNotEmpty() }?.toString())
    }

    fun category(element: JsonElement): BackupCategory {
        val f = fieldsOf(element)
        val id = f.text("id")
        val name = f.text("name")
        val category =
            Category(
                id = id,
                name = name,
                sortOrder = f.intOrNull("sortOrder") ?: 0,
                updatedAtEpochMillis = time.parse(f.textOrNull("updatedAt")) ?: 0L,
                trackUpdates = f.boolOrNull("trackUpdates") ?: true,
                sortMode = CategorySortMode.fromStored(f.textOrNull("sortMode")),
                sortDescending = f.boolOrNull("sortDescending") ?: false,
                showInLibrary = f.boolOrNull("showInLibrary") ?: true,
            )
        return BackupCategory(
            category = category,
            manualOrder = f.looseTextListOrEmpty("manualOrder"),
            deleted = f.boolOrNull("deleted") ?: false,
        )
    }

    fun history(element: JsonElement): HistoryRecord {
        val f = fieldsOf(element)
        val extensionId = f.text("extensionId")
        val mangaId = f.text("mangaId")
        val sourceLabel = f.text("sourceLabel")
        val title = f.text("title")
        // Dart wants a non null subtitle; a file without one reads as empty (leniency one).
        val subtitle = f.textOrNull("subtitle").orEmpty()
        val chapterIndex = f.intOrNull("chapterIndex") ?: 0
        val chapterId = f.textOrNull("chapterId") ?: BackupHistory.NO_CHAPTER_ID
        val chapterNumber = f.doubleOrNull("chapterNumber")
        val progressFraction = f.doubleOrNull("progressFraction") ?: 0.0
        val timeReadMs = f.longOrNull("timeReadMs") ?: 0L
        val isNovel = f.boolOrNull("isNovel") ?: false
        val timestamp = time.parse(f.textOrNull("timestamp")) ?: time.now()
        val coverUrl = f.textOrNull("coverUrl")
        val updatedAt = time.parse(f.textOrNull("updatedAt")) ?: timestamp
        return HistoryRecord(
            series = SeriesRef(sourceId = extensionId, mangaId = mangaId),
            chapterId = chapterId,
            sourceLabel = sourceLabel,
            title = title,
            chapterLabel = subtitle,
            chapterIndex = chapterIndex,
            chapterNumber = chapterNumber,
            progressFraction = progressFraction,
            timeReadMs = timeReadMs,
            isNovel = isNovel,
            timestampEpochMillis = timestamp,
            updatedAtEpochMillis = updatedAt,
            coverUrl = coverUrl,
        )
    }

    fun trackingLink(element: JsonElement): TrackingLink {
        val f = fieldsOf(element)
        return TrackingLink(
            series = SeriesRef(sourceId = f.text("extensionId"), mangaId = f.text("mangaId")),
            tracker = f.text("tracker"),
            trackerMediaId = f.text("trackerMediaId"),
        )
    }

    fun repo(element: JsonElement): SavedRepo {
        val f = fieldsOf(element)
        val url = f.text("url")
        // Dart reads only the url; a repo without a readable name is shown by its address.
        val name = runCatchingProblem { f.textOrNull("name") }.orEmpty().ifBlank { url }
        return SavedRepo(url = url, name = name)
    }

    fun download(element: JsonElement): BackupDownload {
        val f = fieldsOf(element)
        return BackupDownload(
            extensionId = f.text("extensionId"),
            mangaId = f.text("mangaId"),
            chapterId = f.text("chapterId"),
            downloadedAtEpochMillis = runCatchingProblem { time.parse(f.textOrNull("downloadedAt")) } ?: 0L,
        )
    }

    fun extensionId(element: JsonElement): String = Fields.textOf(element) ?: throw RecordProblem("the id is not text")

    private fun fieldsOf(element: JsonElement): Fields = Fields(element as? JsonObject ?: throw RecordProblem("it is not an object"))

    // Dart casts every linked source to a map of three texts, so a bad one makes the whole title unreadable.
    private fun checkLinkedSource(element: JsonElement) {
        val f = fieldsOf(element)
        f.text("extensionId")
        f.text("mangaId")
        f.text("sourceLabel")
    }

    // A Dart `String` rating name it does not know is `unknown`; a null one stays null.
    private fun ratingOf(stored: String?): ContentRating? =
        if (stored ==
            null
        ) {
            null
        } else {
            StoredNames.ratingOf(stored) ?: ContentRating.Unknown
        }

    private inline fun <T> runCatchingProblem(block: () -> T?): T? =
        try {
            block()
        } catch (e: RecordProblem) {
            null
        }
}
