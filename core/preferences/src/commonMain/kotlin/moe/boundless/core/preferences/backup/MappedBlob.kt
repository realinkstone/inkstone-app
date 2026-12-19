package moe.boundless.core.preferences.backup

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.BackupSections

/**
 * The shared half of an adapter (backup design 4.2 and 4.3). A subclass says which fields it [mapped], reads them from its
 * store ([currentFields]) and writes them to it ([apply]). This class keeps the rest of the blob in the [retained] blobs and
 * lays the current mapped fields over them on [read], so a field Kotlin does not know goes back out untouched.
 *
 * [dropped] names fields that are neither mapped nor kept: they are never read from a file (the unlock flag of the content
 * settings).
 */
internal abstract class MappedBlob(
    final override val key: String,
    private val retained: RetainedBlobs,
    private val mapped: Set<String>,
    private val dropped: Set<String> = emptySet(),
) : PreferenceBlob {
    final override val section: BackupSectionId = BackupSections.ofStoreKey(key)

    /** The mapped fields as the store holds them now. */
    protected abstract suspend fun currentFields(): JsonObject

    /** Replaces the mapped fields of the store with those of [incoming]. A missing or damaged field takes its default. */
    protected abstract suspend fun apply(incoming: JsonObject)

    final override suspend fun read(): JsonObject? =
        try {
            val members = LinkedHashMap<String, JsonElement>()
            retained.get(key)?.let { members.putAll(it.without(mapped + dropped)) }
            members.putAll(currentFields())
            JsonObject(members)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            null
        }

    final override suspend fun write(blob: JsonObject): Outcome<Unit> =
        try {
            apply(blob)
            retained.put(key, blob.without(mapped + dropped))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            Outcome.Failure(AppError.Storage(STORAGE_FAILURE))
        }

    private companion object {
        const val STORAGE_FAILURE = "Your settings could not be restored. Try again."
    }
}
