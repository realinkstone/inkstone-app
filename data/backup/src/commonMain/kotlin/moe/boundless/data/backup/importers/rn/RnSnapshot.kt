package moe.boundless.data.backup.importers.rn

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/** Boundless 2's iCloud `library-snapshot.json` (version 1, no `exportedAt`), brought to the layout of its backups. */
internal object RnSnapshot {
    /** Whether [json] is a snapshot: version 1, no `exportedAt`, and the lists of a snapshot. */
    fun isSnapshot(json: JsonObject): Boolean {
        if ((json["version"] as? JsonPrimitive)?.content != "1" || json.containsKey("exportedAt")) return false
        return json["mangaCategoryIds"] is JsonObject ||
            json["progress"] is JsonArray ||
            json["library"].list().any { it is JsonObject && it.containsKey("sourceId") }
    }

    /** [snapshot] in the layout of a version 3 backup. */
    fun toBackup(snapshot: JsonObject): JsonObject =
        buildJsonObject {
            put("version", JsonPrimitive(BACKUP_VERSION))
            put("exportedAt", snapshot["updatedAt"] ?: JsonNull)
            put(
                "library",
                buildJsonObject {
                    put("entries", JsonArray(snapshot["library"].list().mapNotNull { it.objOrNull() }.map { entry(it) }))
                    copy(snapshot, "progress")
                    copy(snapshot, "categories")
                    copy(snapshot, "mangaCategoryIds")
                },
            )
        }

    private fun entry(row: JsonObject): JsonObject =
        buildJsonObject {
            put(
                "manga",
                buildJsonObject {
                    rename(row, "sourceId", "sourceId")
                    rename(row, "mangaId", "id")
                    rename(row, "title", "title")
                    rename(row, "coverUrl", "coverURL")
                    rename(row, "author", "author")
                    rename(row, "tags", "tags")
                    rename(row, "status", "status")
                    rename(row, "medium", "medium")
                    rename(row, "contentRating", "contentRating")
                },
            )
            rename(row, "addedAt", "addedAt")
            rename(row, "knownChapterIds", "knownChapterIds")
            rename(row, "newChapterCount", "newChapterCount")
        }

    private fun JsonObjectBuilder.rename(
        from: JsonObject,
        key: String,
        to: String,
    ) {
        val value: JsonElement? = from[key]
        if (value != null) put(to, value)
    }

    private fun JsonObjectBuilder.copy(
        from: JsonObject,
        key: String,
    ) = rename(from, key, key)

    private const val BACKUP_VERSION = 3
}
