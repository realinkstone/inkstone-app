package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.model.library.UpdatesFeedSettings
import moe.boundless.core.preferences.UpdatesFeedPreferences

/**
 * `updates_feed_preferences_store_v1` over [UpdatesFeedPreferences], under the Flutter names: `limit` (50, 100, 200, 500 or 1000; any
 * other value reads as 200) and `groupByDate`.
 */
internal class UpdatesFeedPreferencesBlob(
    private val preferences: UpdatesFeedPreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.UPDATES_FEED, retained, setOf("limit", "groupByDate")) {
    override suspend fun currentFields(): JsonObject {
        val settings = preferences.settings.first()
        return buildJsonObject {
            put("limit", settings.limit)
            put("groupByDate", settings.groupByDate)
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val defaults = UpdatesFeedSettings()
        val limit =
            (incoming["limit"] as? JsonPrimitive)
                ?.takeIf { !it.isString }
                ?.content
                ?.toDoubleOrNull()
                ?.toInt()
        preferences.update {
            UpdatesFeedSettings(
                limit = UpdatesFeedSettings.limitOf(limit),
                groupByDate = incoming.flag("groupByDate", defaults.groupByDate),
            )
        }
    }
}
