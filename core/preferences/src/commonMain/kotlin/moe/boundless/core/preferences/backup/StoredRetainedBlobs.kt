package moe.boundless.core.preferences.backup

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSections
import moe.boundless.core.model.backup.StorePolicy

/**
 * [RetainedBlobs] over a [RetainedStorage]. The document is `{ "<store key>": <blob>, ..., "__exportedAt": { "<store key>":
 * <millis> } }`: the blobs sit directly under their keys, and the one reserved member keeps when the file of each came from, for
 * the rule of the stores that merge. A damaged document reads as empty and is replaced by the next write.
 */
internal class StoredRetainedBlobs(
    private val storage: RetainedStorage,
    private val pin: DevicePin,
) : RetainedBlobs {
    override suspend fun get(key: String): JsonObject? = readOr(null) { it.blobs[key] }

    override suspend fun all(): Map<String, JsonObject> = readOr(emptyMap()) { it.sortedBlobs() }

    override suspend fun put(
        key: String,
        blob: JsonObject,
        exportedAtEpochMillis: Long?,
    ): Outcome<Unit> {
        if (key.isBlank() || key == EXPORTED_AT) return Outcome.Failure(AppError.InvalidInput(BAD_KEY))
        if (BackupSections.isDeviceLocal(key)) return Outcome.Success(Unit)
        val stored = BlobSanitizer.sanitized(key, blob, hasPin = BlobSanitizer.dependsOnPin(key) && pin.hasPin(key))
        if (stored.toString().length > RetainedBlobs.MAX_BLOB_CHARS) return Outcome.Failure(AppError.InvalidInput(TOO_BIG))
        return edit { document ->
            val existing = document.blobs[key]
            val keepExisting =
                existing != null &&
                    BackupSections.policyOf(key) == StorePolicy.MergeById &&
                    !isNewer(exportedAtEpochMillis, document.times[key])
            if (keepExisting) return@edit
            if (stored.isEmpty()) {
                document.blobs.remove(key)
                document.times.remove(key)
            } else {
                document.blobs[key] = stored
                if (exportedAtEpochMillis == null) document.times.remove(key) else document.times[key] = exportedAtEpochMillis
            }
        }
    }

    override suspend fun remove(key: String): Outcome<Unit> =
        edit { document ->
            document.blobs.remove(key)
            document.times.remove(key)
        }

    private suspend fun <T> readOr(
        fallback: T,
        block: (Document) -> T,
    ): T =
        try {
            block(Document.parse(storage.read()))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            fallback
        }

    private suspend fun edit(change: (Document) -> Unit): Outcome<Unit> {
        var tooBig = false
        try {
            storage.update { text ->
                tooBig = false
                val document = Document.parse(text)
                change(document)
                val next = document.render()
                if (next != null && next.length > RetainedBlobs.MAX_TOTAL_CHARS) {
                    tooBig = true
                    text
                } else {
                    next
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            return Outcome.Failure(AppError.Storage(STORAGE_FAILURE))
        }
        return if (tooBig) Outcome.Failure(AppError.InvalidInput(TOO_MUCH)) else Outcome.Success(Unit)
    }

    // A time never seen replaces nothing; a blob with no recorded time is replaced by any known one.
    private fun isNewer(
        incoming: Long?,
        existing: Long?,
    ): Boolean = incoming != null && (existing == null || incoming > existing)

    private class Document(
        val blobs: MutableMap<String, JsonObject>,
        val times: MutableMap<String, Long>,
    ) {
        fun sortedBlobs(): Map<String, JsonObject> = blobs.entries.sortedBy { it.key }.associate { it.key to it.value }

        fun render(): String? {
            if (blobs.isEmpty()) return null
            val members = LinkedHashMap<String, JsonElement>()
            members.putAll(sortedBlobs())
            val kept = times.filterKeys { it in blobs }
            if (kept.isNotEmpty()) {
                members[EXPORTED_AT] = JsonObject(kept.entries.sortedBy { it.key }.associate { it.key to JsonPrimitive(it.value) })
            }
            return JsonObject(members).toString()
        }

        companion object {
            private val json = Json

            fun parse(text: String?): Document {
                val root =
                    try {
                        text?.let { json.parseToJsonElement(it) } as? JsonObject
                    } catch (
                        @Suppress("SwallowedException") damaged: IllegalArgumentException,
                    ) {
                        null
                    }
                val blobs = LinkedHashMap<String, JsonObject>()
                val times = LinkedHashMap<String, Long>()
                if (root != null) {
                    for ((key, value) in root) {
                        if (key == EXPORTED_AT) continue
                        if (value is JsonObject) blobs[key] = value
                    }
                    (root[EXPORTED_AT] as? JsonObject)?.forEach { (key, value) ->
                        (value as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull?.let { times[key] = it }
                    }
                }
                return Document(blobs, times)
            }
        }
    }

    private companion object {
        const val EXPORTED_AT = "__exportedAt"
        const val BAD_KEY = "This backup holds a settings entry with no usable name."
        const val TOO_BIG = "This backup holds a settings entry that is too large to keep."
        const val TOO_MUCH = "This backup holds more settings than can be kept."
        const val STORAGE_FAILURE = "Your settings could not be restored. Try again."
    }
}
