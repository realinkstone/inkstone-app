package moe.boundless.data.testing

import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.BackupSections
import moe.boundless.core.preferences.backup.PreferenceBlob
import moe.boundless.core.preferences.backup.PreferenceBlobs
import moe.boundless.core.preferences.backup.RetainedBlobs

/**
 * One preference store in memory: [write] keeps the blob whole and [read] gives it back, so a feature test can restore and
 * export settings without a DataStore. The real adapters keep the fields they do not map apart; this one has no fields of its own.
 */
public class FakePreferenceBlob(
    override val key: String,
    initial: JsonObject? = JsonObject(emptyMap()),
    override val section: BackupSectionId = BackupSections.ofStoreKey(key),
) : PreferenceBlob {
    /** The blob now. Null makes [read] answer null, as a store that cannot be read does. */
    public var current: JsonObject? = initial

    /** When set, [write] fails with this error and changes nothing, and [read] answers null. */
    public var failWith: AppError? = null

    /** Every blob [write] accepted, oldest first. */
    public val written: MutableList<JsonObject> = mutableListOf()

    override suspend fun read(): JsonObject? = if (failWith != null) null else current

    override suspend fun write(blob: JsonObject): Outcome<Unit> {
        failWith?.let { return Outcome.Failure(it) }
        written += blob
        current = blob
        return Outcome.Success(Unit)
    }
}

/** [PreferenceBlobs] over [FakePreferenceBlob]s, with the [retained] blobs a restore puts the rest in. */
public class FakePreferenceBlobs(
    blobs: List<PreferenceBlob> = emptyList(),
    /** The retained blobs, in memory and following the rules of the real ones. */
    public val retained: RetainedBlobs = RetainedBlobs.inMemory(),
) : PreferenceBlobs {
    private val adapters: List<PreferenceBlob> = blobs

    override fun all(): List<PreferenceBlob> = adapters

    override fun blobFor(key: String): PreferenceBlob? = adapters.firstOrNull { it.key == key }

    /** Ways to build one. */
    public companion object {
        /** Adapters for the given store keys, each starting empty. */
        public fun ofKeys(vararg keys: String): FakePreferenceBlobs = FakePreferenceBlobs(keys.map { FakePreferenceBlob(it) })
    }
}
