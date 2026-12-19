package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.library.LibraryUpdateSettings

internal class DataStoreLibraryUpdatePreferences(
    private val store: DataStore<Preferences>,
) : LibraryUpdatePreferences {
    // Other keys share this file, so without this an unrelated write would reschedule the background check.
    override val settings: Flow<LibraryUpdateSettings> = store.data.map { it.toUpdateSettings() }.distinctUntilChanged()

    override suspend fun update(change: (LibraryUpdateSettings) -> LibraryUpdateSettings) {
        // The change is applied to the value read inside the edit, so two writers of different fields cannot lose each other's.
        store.edit { preferences ->
            val current = preferences.toUpdateSettings()
            // An interval that is not offered is stored as the default, the value a reader would see for it anyway.
            val next = change(current).let { it.copy(checkIntervalHours = offeredInterval(it.checkIntervalHours)) }
            preferences.setIfChanged(AUTO_CHECK, current.autoCheckEnabled, next.autoCheckEnabled)
            preferences.setIfChanged(INTERVAL_HOURS, current.checkIntervalHours, next.checkIntervalHours)
            preferences.setIfChanged(NOTIFY, current.notifyOnNewChapters, next.notifyOnNewChapters)
            preferences.setIfChanged(PER_TITLE, current.perTitleNotifications, next.perTitleNotifications)
            preferences.setIfChanged(HIDE_CONTENT, current.hideNotificationContent, next.hideNotificationContent)
            preferences.setIfChanged(SKIP_COMPLETED, current.skipCompletedTitles, next.skipCompletedTitles)
            preferences.setIfChanged(SKIP_UNREAD, current.skipUnreadTitles, next.skipUnreadTitles)
            preferences.setIfChanged(WIFI_ONLY, current.wifiOnly, next.wifiOnly)
            preferences.setIfChanged(UNMETERED_ONLY, current.unmeteredOnly, next.unmeteredOnly)
            preferences.setIfChanged(SMART_SKIP, current.smartSkip, next.smartSkip)
            preferences.setIfChanged(EXCLUDE_UNCATEGORIZED, current.excludeUncategorized, next.excludeUncategorized)
        }
    }

    private fun Preferences.toUpdateSettings(): LibraryUpdateSettings {
        val defaults = LibraryUpdateSettings()
        val stored = StoredValues(this)
        return LibraryUpdateSettings(
            autoCheckEnabled = stored.flag(AUTO_CHECK, defaults.autoCheckEnabled),
            checkIntervalHours = offeredInterval(stored.number(INTERVAL_HOURS)),
            notifyOnNewChapters = stored.flag(NOTIFY, defaults.notifyOnNewChapters),
            perTitleNotifications = stored.flag(PER_TITLE, defaults.perTitleNotifications),
            hideNotificationContent = stored.flag(HIDE_CONTENT, defaults.hideNotificationContent),
            skipCompletedTitles = stored.flag(SKIP_COMPLETED, defaults.skipCompletedTitles),
            skipUnreadTitles = stored.flag(SKIP_UNREAD, defaults.skipUnreadTitles),
            wifiOnly = stored.flag(WIFI_ONLY, defaults.wifiOnly),
            unmeteredOnly = stored.flag(UNMETERED_ONLY, defaults.unmeteredOnly),
            smartSkip = stored.flag(SMART_SKIP, defaults.smartSkip),
            excludeUncategorized = stored.flag(EXCLUDE_UNCATEGORIZED, defaults.excludeUncategorized),
        )
    }

    /** [hours] when the page offers it (1, 3, 6, 12 or 24), else the default of twelve. */
    private fun offeredInterval(hours: Int?): Int =
        if (hours != null &&
            hours in OFFERED_HOURS
        ) {
            hours
        } else {
            LibraryUpdateSettings.DEFAULT_INTERVAL_HOURS
        }

    private companion object {
        // The Flutter choices, the same list the Library Updates page offers.
        val OFFERED_HOURS = setOf(1, 3, 6, 12, 24)

        val AUTO_CHECK = booleanPreferencesKey("update_auto_check")
        val INTERVAL_HOURS = intPreferencesKey("update_interval_hours")
        val NOTIFY = booleanPreferencesKey("update_notify")
        val PER_TITLE = booleanPreferencesKey("update_per_title")
        val HIDE_CONTENT = booleanPreferencesKey("update_hide_content")
        val SKIP_COMPLETED = booleanPreferencesKey("update_skip_completed")
        val SKIP_UNREAD = booleanPreferencesKey("update_skip_unread")
        val WIFI_ONLY = booleanPreferencesKey("update_wifi_only")
        val UNMETERED_ONLY = booleanPreferencesKey("update_unmetered_only")
        val SMART_SKIP = booleanPreferencesKey("update_smart_skip")
        val EXCLUDE_UNCATEGORIZED = booleanPreferencesKey("update_exclude_uncategorized")
    }
}
