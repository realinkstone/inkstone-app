package moe.boundless.core.preferences.backup

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.preferences.LibraryUpdatePreferences

/** `library_update_preferences_store_v1` over [LibraryUpdatePreferences]: all eleven fields. */
internal class LibraryUpdatePreferencesBlob(
    private val preferences: LibraryUpdatePreferences,
    retained: RetainedBlobs,
) : MappedBlob(StoreKeys.LIBRARY_UPDATE, retained, FIELDS) {
    override suspend fun currentFields(): JsonObject {
        val settings = preferences.settings.first()
        return buildJsonObject {
            put("autoCheckEnabled", settings.autoCheckEnabled)
            put("checkIntervalHours", settings.checkIntervalHours)
            put("notifyOnNewChapters", settings.notifyOnNewChapters)
            put("perTitleNotifications", settings.perTitleNotifications)
            put("hideNotificationContent", settings.hideNotificationContent)
            put("skipCompletedTitles", settings.skipCompletedTitles)
            put("skipUnreadTitles", settings.skipUnreadTitles)
            put("wifiOnly", settings.wifiOnly)
            put("unmeteredOnly", settings.unmeteredOnly)
            put("smartSkip", settings.smartSkip)
            put("excludeUncategorized", settings.excludeUncategorized)
        }
    }

    // The store itself holds an interval to the hours the page offers, so any other number lands on the default.
    override suspend fun apply(incoming: JsonObject) {
        val defaults = LibraryUpdateSettings()
        preferences.update {
            LibraryUpdateSettings(
                autoCheckEnabled = incoming.flag("autoCheckEnabled", defaults.autoCheckEnabled),
                checkIntervalHours = incoming.wholeNumber("checkIntervalHours") ?: defaults.checkIntervalHours,
                notifyOnNewChapters = incoming.flag("notifyOnNewChapters", defaults.notifyOnNewChapters),
                perTitleNotifications = incoming.flag("perTitleNotifications", defaults.perTitleNotifications),
                hideNotificationContent = incoming.flag("hideNotificationContent", defaults.hideNotificationContent),
                skipCompletedTitles = incoming.flag("skipCompletedTitles", defaults.skipCompletedTitles),
                skipUnreadTitles = incoming.flag("skipUnreadTitles", defaults.skipUnreadTitles),
                wifiOnly = incoming.flag("wifiOnly", defaults.wifiOnly),
                unmeteredOnly = incoming.flag("unmeteredOnly", defaults.unmeteredOnly),
                smartSkip = incoming.flag("smartSkip", defaults.smartSkip),
                excludeUncategorized = incoming.flag("excludeUncategorized", defaults.excludeUncategorized),
            )
        }
    }

    private companion object {
        val FIELDS =
            setOf(
                "autoCheckEnabled",
                "checkIntervalHours",
                "notifyOnNewChapters",
                "perTitleNotifications",
                "hideNotificationContent",
                "skipCompletedTitles",
                "skipUnreadTitles",
                "wifiOnly",
                "unmeteredOnly",
                "smartSkip",
                "excludeUncategorized",
            )
    }
}
