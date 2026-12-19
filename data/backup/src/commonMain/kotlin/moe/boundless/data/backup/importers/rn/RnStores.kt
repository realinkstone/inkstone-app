package moe.boundless.data.backup.importers.rn

import kotlinx.serialization.json.JsonObject

/** The preference blobs of a Boundless 2 file, each under its Flutter store key, for the parts of `settings` the file has. */
internal object RnStores {
    fun of(
        rn: JsonObject,
        settings: JsonObject,
        notes: MutableList<String>,
    ): Map<String, JsonObject> {
        val stores = LinkedHashMap<String, JsonObject>()

        fun put(
            key: String,
            blob: JsonObject?,
        ) {
            if (blob != null) stores[key] = blob
        }
        // The flat `preferences` of a backup wins over the saved library preferences, key by key.
        val preferences =
            if (rn["preferences"] is JsonObject || settings["libraryPreferences"] is JsonObject) {
                JsonObject(settings["libraryPreferences"].obj() + rn["preferences"].obj())
            } else {
                null
            }
        put(RnSettings.Keys.LIBRARY, RnSettings.library(preferences))
        put(RnSettings.Keys.THEME, RnSettings.theme(settings["theme"].objOrNull()))
        put(RnSettings.Keys.READING, RnSettings.reading(settings["readingPreferences"].objOrNull()))
        put(RnSettings.Keys.CONTENT, RnSettings.content(settings["contentSettings"].objOrNull()))
        put(RnSettings.Keys.PARENTAL, RnSettings.parental(settings["parentalControls"].objOrNull()))
        put(RnSettings.Keys.APP_LOCK, RnSettings.appLock(settings["appLock"].objOrNull()))
        val downloads = settings["downloadPreferences"].objOrNull()
        if (RnSettings.downloadFilter(downloads)) notes.add("auto download category filter")
        put(RnSettings.Keys.DOWNLOADS, RnSettings.downloads(downloads))
        val updates = settings["libraryUpdate"].objOrNull()
        if (RnSettings.updateExclusions(updates)) notes.add("update check category exclusions")
        put(RnSettings.Keys.LIBRARY_UPDATE, RnSettings.libraryUpdate(updates))
        return stores
    }
}
