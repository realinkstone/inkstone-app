package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.StatisticsPeriod
import moe.boundless.core.model.library.StatisticsSettings
import moe.boundless.core.preferences.StatisticsPreferences
import moe.boundless.core.preferences.reader.text

/**
 * `statistics_preferences_store_v1` over [StatisticsPreferences], under the Flutter names: `collectEnabled`, `period` (`week`, `month`,
 * `threeMonths` or `allTime`), `contentKind` (`all`, `comics` or `novels`) and `showReadingTimeEstimate`.
 */
internal class StatisticsPreferencesBlob(
    private val preferences: StatisticsPreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.STATISTICS, retained, setOf("collectEnabled", "period", "contentKind", "showReadingTimeEstimate")) {
    override suspend fun currentFields(): JsonObject {
        val settings = preferences.settings.first()
        return buildJsonObject {
            put("collectEnabled", settings.collectEnabled)
            put("period", settings.period.storedName)
            put("contentKind", settings.contentKind.name.lowercase())
            put("showReadingTimeEstimate", settings.showReadingTimeEstimate)
        }
    }

    override suspend fun apply(incoming: JsonObject) {
        val defaults = StatisticsSettings()
        val kind = incoming.text("contentKind")?.lowercase()
        preferences.update {
            StatisticsSettings(
                collectEnabled = incoming.flag("collectEnabled", defaults.collectEnabled),
                period = StatisticsPeriod.of(incoming.text("period"), defaults.period),
                contentKind = LibraryContentType.entries.firstOrNull { it.name.lowercase() == kind } ?: defaults.contentKind,
                showReadingTimeEstimate = incoming.flag("showReadingTimeEstimate", defaults.showReadingTimeEstimate),
            )
        }
    }
}
