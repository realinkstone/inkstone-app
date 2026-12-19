package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.StatisticsPeriod
import moe.boundless.core.model.library.StatisticsSettings

internal class DataStoreStatisticsPreferences(
    private val store: DataStore<Preferences>,
) : StatisticsPreferences {
    // Other keys share this file, so without this an unrelated write would refresh the Stats tab.
    override val settings: Flow<StatisticsSettings> = store.data.map { it.toSettings() }.distinctUntilChanged()

    override suspend fun update(change: (StatisticsSettings) -> StatisticsSettings) {
        // The change is applied to the value read inside the edit, so two writers of different fields cannot lose each other's.
        store.edit { preferences ->
            val current = preferences.toSettings()
            val next = change(current)
            if (next.collectEnabled != current.collectEnabled) preferences[COLLECT] = next.collectEnabled
            if (next.period != current.period) preferences[PERIOD] = next.period.storedName
            if (next.contentKind != current.contentKind) preferences[KIND] = next.contentKind.name
            if (next.showReadingTimeEstimate != current.showReadingTimeEstimate) preferences[ESTIMATE] = next.showReadingTimeEstimate
        }
    }

    private fun Preferences.toSettings(): StatisticsSettings {
        val defaults = StatisticsSettings()
        return StatisticsSettings(
            collectEnabled = this[COLLECT] ?: defaults.collectEnabled,
            period = StatisticsPeriod.of(this[PERIOD], defaults.period),
            contentKind = LibraryContentType.entries.firstOrNull { it.name == this[KIND] } ?: defaults.contentKind,
            showReadingTimeEstimate = this[ESTIMATE] ?: defaults.showReadingTimeEstimate,
        )
    }

    private companion object {
        val COLLECT = booleanPreferencesKey("statistics_collect_enabled")
        val PERIOD = stringPreferencesKey("statistics_period")
        val KIND = stringPreferencesKey("statistics_content_kind")
        val ESTIMATE = booleanPreferencesKey("statistics_show_reading_time_estimate")
    }
}
