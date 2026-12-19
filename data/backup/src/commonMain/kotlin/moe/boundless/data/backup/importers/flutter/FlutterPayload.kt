package moe.boundless.data.backup.importers.flutter

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import moe.boundless.core.model.backup.BackupSections

/**
 * The backup the Flutter app would have written, put together from the stores it left behind (the Flutter `buildBackupPayload`, read
 * from disk instead of from live stores). The result is the canonical payload, so the ordinary backup opener and restore engine take
 * it from here, with the same rules and the same results as a restore from a file. Pure, so a test runs it on made-up stores.
 */
public object FlutterPayload {
    private val json = Json { ignoreUnknownKeys = true }

    // The stores a section owns outright, which travel as arrays in the payload and not as blobs, and what is only of the old install.
    private val notBlobs =
        setOf(
            "library_store_v1",
            "history_store_v1",
            "downloads_store_v1",
            "extensions_store_v1",
            "category_store_v1",
            "error_log_store_v1",
            "local_import_store_v1",
            "local_folder_store_v1",
            "cover_backfill_v1",
            "glass_performance_v1",
            "upscale_benchmark_v2",
            "community_invite_v1",
        )

    private val versioned = Regex(".*_v\\d+$")

    /**
     * The payload as JSON text, or null when the Flutter app left nothing a backup would hold (no library, no history, no sources and no
     * settings).
     */
    public fun assemble(
        data: FlutterAppData,
        exportedAt: String,
    ): String? {
        val library = readStore(data, "library_store_v1")?.array("items")
        val history = readStore(data, "history_store_v1")?.array("entries")
        val categories = readStore(data, "category_store_v1")?.array("categories")?.filterNot { it.flag("deleted") }
        val downloads = readStore(data, "downloads_store_v1")?.array("records")?.mapNotNull { downloadOf(it, exportedAt) }
        val extensions = readStore(data, "extensions_store_v1")
        val blobs = settings(data)

        val extensionIds = extensions?.array("installed")?.mapNotNull { (it as? JsonObject)?.text("id") }
        val repos = extensions?.array("repos")?.mapNotNull(::repoOf)

        val payload =
            buildJsonObject {
                put("version", 1)
                put("exportedAt", exportedAt)
                put("stores", JsonObject(blobs))
                if (!library.isNullOrEmpty()) put("library", JsonArray(library))
                if (!categories.isNullOrEmpty()) put("categories", JsonArray(categories))
                if (!history.isNullOrEmpty()) put("history", JsonArray(history))
                if (!downloads.isNullOrEmpty()) put("downloads", JsonArray(downloads))
                if (!extensionIds.isNullOrEmpty()) put("extensionIds", buildJsonArray { extensionIds.forEach { add(JsonPrimitive(it)) } })
                if (!repos.isNullOrEmpty()) put("repos", JsonArray(repos))
            }
        val empty =
            blobs.isEmpty() && library.isNullOrEmpty() && history.isNullOrEmpty() && extensionIds.isNullOrEmpty() && repos.isNullOrEmpty()
        return if (empty) null else payload.toString()
    }

    // Every other store the preferences hold, by the key a backup names it under.
    private fun settings(data: FlutterAppData): Map<String, JsonElement> {
        val out = LinkedHashMap<String, JsonElement>()
        for (key in data.preferenceKeys().sorted()) {
            if (!versioned.matches(key) || key in notBlobs || BackupSections.isDeviceLocal(key)) continue
            val parsed = parse(data.blob(key) ?: data.preference(key)) as? JsonObject ?: continue
            out[key] = parsed
        }
        return out
    }

    // A store's text from its file when it is in one, else from the preferences, parsed. Text that is not an object is no store.
    private fun readStore(
        data: FlutterAppData,
        key: String,
    ): JsonObject? = parse(data.blob(key) ?: data.preference(key)) as? JsonObject

    private fun parse(text: String?): JsonElement? =
        text?.takeIf(String::isNotBlank)?.let {
            runCatching { json.parseToJsonElement(it) }.getOrNull()
        }

    private fun JsonObject.array(key: String): List<JsonElement>? = (this[key] as? JsonArray)?.toList()

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonElement.flag(key: String): Boolean = (this as? JsonObject)?.get(key)?.jsonPrimitive?.contentOrNull == "true"

    // Only a completed download travels, as the section the Flutter backup writes: which chapter and when.
    private fun downloadOf(
        record: JsonElement,
        fallbackAt: String,
    ): JsonElement? {
        val row = record as? JsonObject ?: return null
        if (row.text("status") != "completed") return null
        val extension = row.text("extensionId") ?: return null
        val manga = row.text("mangaId") ?: return null
        val chapter = row.text("chapterId") ?: return null
        return buildJsonObject {
            put("extensionId", extension)
            put("mangaId", manga)
            put("chapterId", chapter)
            put("downloadedAt", row.text("completedAt") ?: fallbackAt)
        }
    }

    private fun repoOf(element: JsonElement): JsonElement? {
        val row = element as? JsonObject ?: return null
        val url = row.text("url") ?: return null
        return buildJsonObject {
            put("url", url)
            put("name", row.text("name") ?: url)
        }
    }
}
