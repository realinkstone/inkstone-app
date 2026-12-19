package moe.boundless.data.backup.format

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.backup.FlutterTime
import moe.boundless.core.model.backup.ImportedNumbers
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.StoredNames
import moe.boundless.data.backup.json.JsonWriter

/**
 * Writes each record with exactly the keys and JSON kinds the Dart `toJson` of its type writes, in its order, so the
 * Flutter `fromJson` reads it back: integers as integer literals, times as UTC with a `Z`, nulls where Dart writes null.
 */
internal object RecordWriters {
    fun library(
        json: JsonWriter,
        record: BackupLibraryRecord,
    ) {
        val entry = record.entry
        json.beginObject()
        json.text("extensionId", entry.series.sourceId)
        json.text("mangaId", entry.series.mangaId)
        json.text("sourceLabel", entry.sourceLabel)
        json.text("title", entry.title)
        json.text("subtitle", entry.subtitle)
        json.text("coverUrl", entry.coverUrl)
        json.name("imageHeaders")
        val headers = entry.imageHeaders
        if (headers == null) {
            json.nullValue()
        } else {
            json.beginObject()
            for ((key, value) in headers) json.text(key, value)
            json.endObject()
        }
        json.texts("genres", entry.genres)
        json.text("contentRating", StoredNames.of(entry.contentRating))
        json.text("status", entry.status)
        json.int("knownChapterCount", entry.knownChapterCount)
        json.int("newChapterCount", entry.newChapterCount)
        json.texts("categoryIds", entry.categoryIds)
        json.flag("pinned", entry.pinned)
        json.name("linkedSources")
        json.element(linkedSourcesOf(record.linkedSourcesJson))
        json.number("trackerScore", entry.trackerScore)
        json.time("latestChapterAt", entry.latestChapterAtEpochMillis)
        json.text("originalCoverUrl", null)
        json.flag("hasCustomCover", false)
        json.time("addedAt", entry.addedAtEpochMillis)
        json.time("updatedAt", entry.updatedAtEpochMillis)
        json.endObject()
    }

    fun category(
        json: JsonWriter,
        record: BackupCategory,
    ) {
        val category = record.category
        json.beginObject()
        json.text("id", category.id)
        json.text("name", category.name)
        json.int("sortOrder", category.sortOrder)
        json.flag("deleted", record.deleted)
        json.time("updatedAt", category.updatedAtEpochMillis)
        json.flag("trackUpdates", category.trackUpdates)
        json.text("sortMode", category.sortMode.storedName)
        json.flag("sortDescending", category.sortDescending)
        json.flag("showInLibrary", category.showInLibrary)
        json.texts("manualOrder", record.manualOrder)
        json.endObject()
    }

    fun history(
        json: JsonWriter,
        record: HistoryRecord,
    ) {
        json.beginObject()
        json.text("extensionId", record.series.sourceId)
        json.text("mangaId", record.series.mangaId)
        json.text("sourceLabel", record.sourceLabel)
        json.text("title", record.title)
        json.text("subtitle", record.chapterLabel)
        json.int("chapterIndex", record.chapterIndex)
        json.text("chapterId", record.chapterId.takeIf { it != BackupHistory.NO_CHAPTER_ID })
        json.number("chapterNumber", record.chapterNumber)
        json.number("progressFraction", record.progressFraction)
        json.name("timeReadMs")
        json.value(record.timeReadMs)
        json.flag("isNovel", record.isNovel)
        json.time("timestamp", record.timestampEpochMillis)
        json.text("coverUrl", record.coverUrl)
        json.time("updatedAt", record.updatedAtEpochMillis)
        json.endObject()
    }

    fun download(
        json: JsonWriter,
        record: BackupDownload,
    ) {
        json.beginObject()
        json.text("extensionId", record.extensionId)
        json.text("mangaId", record.mangaId)
        json.text("chapterId", record.chapterId)
        json.time("downloadedAt", record.downloadedAtEpochMillis)
        json.endObject()
    }

    fun repo(
        json: JsonWriter,
        repo: SavedRepo,
    ) {
        json.beginObject()
        json.text("url", repo.url)
        json.text("name", repo.name)
        json.endObject()
    }

    fun trackingLink(
        json: JsonWriter,
        link: TrackingLink,
    ) {
        json.beginObject()
        json.text("extensionId", link.series.sourceId)
        json.text("mangaId", link.series.mangaId)
        json.text("tracker", link.tracker)
        json.text("trackerMediaId", link.trackerMediaId)
        json.endObject()
    }

    fun readMarks(
        json: JsonWriter,
        group: ReadMarkGroup,
    ) {
        json.name(ReadMarkGroup.keyOf(group.series))
        json.beginArray()
        for (id in group.chapterIds) json.value(id)
        json.endArray()
    }

    fun importedNumbers(
        json: JsonWriter,
        numbers: ImportedNumbers,
    ) {
        json.name(ReadMarkGroup.keyOf(numbers.series))
        json.beginArray()
        for (key in numbers.numberKeys) json.value(key)
        json.endArray()
    }

    private fun linkedSourcesOf(text: String?): JsonArray {
        if (text == null) return JsonArray(emptyList())
        return try {
            Json.parseToJsonElement(text) as? JsonArray ?: JsonArray(emptyList())
        } catch (e: SerializationException) {
            JsonArray(emptyList())
        }
    }

    private fun JsonWriter.text(
        key: String,
        value: String?,
    ) {
        name(key)
        valueOrNull(value)
    }

    private fun JsonWriter.texts(
        key: String,
        values: Collection<String>,
    ) {
        name(key)
        beginArray()
        for (value in values) value(value)
        endArray()
    }

    private fun JsonWriter.int(
        key: String,
        value: Int?,
    ) {
        name(key)
        if (value == null) nullValue() else value(value)
    }

    private fun JsonWriter.number(
        key: String,
        value: Double?,
    ) {
        name(key)
        if (value == null) nullValue() else value(value)
    }

    private fun JsonWriter.flag(
        key: String,
        value: Boolean,
    ) {
        name(key)
        value(value)
    }

    private fun JsonWriter.time(
        key: String,
        epochMillis: Long?,
    ) {
        name(key)
        if (epochMillis == null) nullValue() else value(FlutterTime.format(epochMillis))
    }
}
