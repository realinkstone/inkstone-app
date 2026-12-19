package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.model.migration.MigrationOptions
import moe.boundless.core.preferences.MigrationPreferences

/**
 * `migration_preferences_store_v1` over [MigrationPreferences], under the Flutter names.
 */
internal class MigrationPreferencesBlob(
    private val preferences: MigrationPreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.MIGRATION, retained, FIELDS) {
    override suspend fun currentFields(): JsonObject {
        val options = preferences.options.first()
        return buildJsonObject {
            put("deepSearch", options.deepSearch)
            put("carryReadProgress", options.carryReadProgress)
            put("carryHistory", options.carryHistory)
            put("carryTrackerLinks", options.carryTrackerLinks)
            put("carryCustomCover", options.carryCustomCover)
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val defaults = MigrationOptions()
        val restored =
            MigrationOptions(
                deepSearch = incoming.flag("deepSearch", defaults.deepSearch),
                carryReadProgress = incoming.flag("carryReadProgress", defaults.carryReadProgress),
                carryHistory = incoming.flag("carryHistory", defaults.carryHistory),
                carryTrackerLinks = incoming.flag("carryTrackerLinks", defaults.carryTrackerLinks),
                carryCustomCover = incoming.flag("carryCustomCover", defaults.carryCustomCover),
            )
        preferences.update { restored }
    }

    private companion object {
        val FIELDS = setOf("deepSearch", "carryReadProgress", "carryHistory", "carryTrackerLinks", "carryCustomCover")
    }
}
