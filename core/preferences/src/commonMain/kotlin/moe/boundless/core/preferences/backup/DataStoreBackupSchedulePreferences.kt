package moe.boundless.core.preferences.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.backup.BackupScheduleSettings
import moe.boundless.core.preferences.setIfChanged

/**
 * [BackupSchedulePreferences] over the app's DataStore. A stored interval or keep count outside the lists the page offers is
 * kept as it is (it stays selectable); only a value that makes no sense, an interval below one hour or a negative count, reads
 * as the default or as unlimited.
 */
internal class DataStoreBackupSchedulePreferences(
    private val store: DataStore<Preferences>,
) : BackupSchedulePreferences {
    // Other keys share this file, so without this an unrelated write would reschedule the work.
    override val settings: Flow<BackupScheduleSettings> = store.data.map { it.toSettings() }.distinctUntilChanged()

    override suspend fun update(change: (BackupScheduleSettings) -> BackupScheduleSettings) {
        // The change is applied to the value read inside the edit, so two writers of different fields cannot lose each other's.
        store.edit { preferences ->
            val current = preferences.toSettings()
            val next = change(current).sanitized()
            preferences.setIfChanged(ENABLED, current.enabled, next.enabled)
            preferences.setIfChanged(INTERVAL_HOURS, current.intervalHours, next.intervalHours)
            preferences.setIfChanged(KEEP_COUNT, current.keepCount, next.keepCount)
            preferences.setIfChanged(SAFETY_SNAPSHOT, current.safetySnapshot, next.safetySnapshot)
            val last = next.lastAtEpochMillis
            when {
                last == null -> preferences.remove(LAST_AT)
                last != current.lastAtEpochMillis -> preferences[LAST_AT] = last
            }
        }
    }

    private fun Preferences.toSettings(): BackupScheduleSettings {
        val defaults = BackupScheduleSettings()
        val values = asMap()
        return BackupScheduleSettings(
            enabled = values[ENABLED] as? Boolean ?: defaults.enabled,
            intervalHours = values[INTERVAL_HOURS] as? Int ?: defaults.intervalHours,
            keepCount = values[KEEP_COUNT] as? Int ?: defaults.keepCount,
            safetySnapshot = values[SAFETY_SNAPSHOT] as? Boolean ?: defaults.safetySnapshot,
            lastAtEpochMillis = values[LAST_AT] as? Long,
        ).sanitized()
    }

    private fun BackupScheduleSettings.sanitized(): BackupScheduleSettings =
        copy(
            intervalHours = if (intervalHours < 1) BackupScheduleSettings.DEFAULT_INTERVAL_HOURS else intervalHours,
            keepCount = keepCount.coerceAtLeast(BackupScheduleSettings.UNLIMITED),
        )

    private companion object {
        val ENABLED = booleanPreferencesKey("backup_auto_enabled")
        val INTERVAL_HOURS = intPreferencesKey("backup_auto_interval_hours")
        val KEEP_COUNT = intPreferencesKey("backup_auto_keep_count")
        val SAFETY_SNAPSHOT = booleanPreferencesKey("backup_safety_snapshot")
        val LAST_AT = longPreferencesKey("backup_auto_last_at_millis")
    }
}
