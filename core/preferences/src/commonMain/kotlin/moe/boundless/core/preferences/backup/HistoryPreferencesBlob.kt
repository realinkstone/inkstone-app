package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.model.library.HistorySettings
import moe.boundless.core.preferences.HistoryPreferences
import moe.boundless.core.preferences.reader.text

/**
 * `history_preferences_store_v1` over [HistoryPreferences]: the sort order, the date grouping and starting on Downloaded offline.
 */
internal class HistoryPreferencesBlob(
    private val preferences: HistoryPreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.HISTORY, retained, setOf("sortOrder", "groupByDate", "openDownloadedWhenOffline")) {
    override suspend fun currentFields(): JsonObject {
        val settings = preferences.settings.first()
        return buildJsonObject {
            put("sortOrder", BlobNames.historySort.of(settings.sortOrder))
            put("groupByDate", settings.groupByDate)
            put("openDownloadedWhenOffline", settings.openDownloadedWhenOffline)
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val defaults = HistorySettings()
        preferences.update { current ->
            current.copy(
                sortOrder = BlobNames.historySort.read(incoming.text("sortOrder"), defaults.sortOrder),
                groupByDate = incoming.flag("groupByDate", defaults.groupByDate),
                openDownloadedWhenOffline = incoming.flag("openDownloadedWhenOffline", defaults.openDownloadedWhenOffline),
            )
        }
    }
}
