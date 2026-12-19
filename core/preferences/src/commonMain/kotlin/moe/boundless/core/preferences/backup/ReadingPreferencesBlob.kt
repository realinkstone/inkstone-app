package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.preferences.reader.ReaderPreferences
import moe.boundless.core.preferences.reader.ReaderSettingsJson

/**
 * `reading_preferences_store_v1` over [ReaderPreferences]. The whole `ReaderSettings` document is the blob: the store keeps the
 * Flutter shape, so [ReaderSettingsJson] reads and writes it as it is. A top level member the document does not have rides in
 * the retained blob.
 */
internal class ReadingPreferencesBlob(
    private val preferences: ReaderPreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.READING, retained, FIELDS) {
    override suspend fun currentFields(): JsonObject = ReaderSettingsJson.documentOf(preferences.settings.first())

    override suspend fun apply(incoming: JsonObject) {
        val restored = ReaderSettingsJson.documentFrom(incoming)
        preferences.update { restored }
    }

    private companion object {
        val FIELDS = setOf("comics", "novels", "readingModeOverrides", "titleReadingModeOverrides", "titleColorFilters")
    }
}
