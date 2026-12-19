package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import moe.boundless.core.model.search.SearchSettings
import moe.boundless.core.preferences.SearchPreferences
import moe.boundless.core.preferences.reader.text

/**
 * `search_preferences_store_v1` over [SearchPreferences]: all five fields. The excluded sources are written sorted, as the
 * Flutter store writes them.
 */
internal class SearchPreferencesBlob(
    private val preferences: SearchPreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.SEARCH, retained, FIELDS) {
    override suspend fun currentFields(): JsonObject {
        val settings = preferences.settings.first()
        return buildJsonObject {
            put("saveHistory", settings.saveHistory)
            put("matchScope", BlobNames.searchScope.of(settings.matchScope))
            put("contentKind", BlobNames.searchKind.of(settings.contentKind))
            put("hideEmptySources", settings.hideEmptySources)
            put("alternateNames", settings.alternateNames)
            putJsonArray("excludedSourceIds") { settings.excludedSourceIds.sorted().forEach { add(JsonPrimitive(it)) } }
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val defaults = SearchSettings()
        preferences.update {
            SearchSettings(
                saveHistory = incoming.flag("saveHistory", defaults.saveHistory),
                matchScope = BlobNames.searchScope.read(incoming.text("matchScope"), defaults.matchScope),
                contentKind = BlobNames.searchKind.read(incoming.text("contentKind"), defaults.contentKind),
                hideEmptySources = incoming.flag("hideEmptySources", defaults.hideEmptySources),
                excludedSourceIds = incoming.stringList("excludedSourceIds")?.toSet() ?: defaults.excludedSourceIds,
                alternateNames = incoming.flag("alternateNames", defaults.alternateNames),
            )
        }
    }

    private companion object {
        val FIELDS = setOf("saveHistory", "matchScope", "contentKind", "hideEmptySources", "excludedSourceIds", "alternateNames")
    }
}
