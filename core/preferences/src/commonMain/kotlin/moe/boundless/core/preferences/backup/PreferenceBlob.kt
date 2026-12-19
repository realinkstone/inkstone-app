package moe.boundless.core.preferences.backup

import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId

/**
 * One Flutter preference store as the `stores` map of a backup file holds it (backup design 4.2): the store's persistence
 * [key], the [section] it is filed under, and a way to read and replace the fields this build maps.
 *
 * A blob is a JSON object. The fields Kotlin has a home for travel to and from the real store; every other field of an
 * incoming blob is kept in the retained blobs and laid back over [read], so a field this build does not know goes out of the
 * next export untouched.
 */
public interface PreferenceBlob {
    /** The Flutter persistence key, such as `library_preferences_store_v1`. */
    public val key: String

    /** The section the key is filed under in `BackupSections`. */
    public val section: BackupSectionId

    /**
     * The blob as an export writes it: the retained fields with the current mapped fields over them. Null when the store cannot
     * be read, in which case the export leaves the key out.
     */
    public suspend fun read(): JsonObject?

    /**
     * Replaces the mapped fields of the store with those of [blob] (a missing or damaged field takes its default, a name this
     * build does not know takes the default of its enum) and keeps the other fields in the retained blobs. A failure carries a
     * sentence that is safe to show; the fields applied before it stay applied, each being a valid setting of its own.
     */
    public suspend fun write(blob: JsonObject): Outcome<Unit>
}
