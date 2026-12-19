package moe.boundless.core.preferences.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import moe.boundless.core.preferences.DataStoreAppLockPreferences
import moe.boundless.core.preferences.DataStoreChapterBookmarks
import moe.boundless.core.preferences.DataStoreChapterListPreferences
import moe.boundless.core.preferences.DataStoreContentPreferences
import moe.boundless.core.preferences.DataStoreCoverPanoramaPreferences
import moe.boundless.core.preferences.DataStoreDownloadPreferences
import moe.boundless.core.preferences.DataStoreHistoryPreferences
import moe.boundless.core.preferences.DataStoreLibraryContentPreferences
import moe.boundless.core.preferences.DataStoreLibraryPreferences
import moe.boundless.core.preferences.DataStoreLibraryUpdatePreferences
import moe.boundless.core.preferences.DataStoreMigrationPreferences
import moe.boundless.core.preferences.DataStoreNavLayoutPreferences
import moe.boundless.core.preferences.DataStoreParentalControlsPreferences
import moe.boundless.core.preferences.DataStoreSearchPreferences
import moe.boundless.core.preferences.DataStoreSeriesPagePreferences
import moe.boundless.core.preferences.DataStoreSourceSafetyPreferences
import moe.boundless.core.preferences.DataStoreStatisticsPreferences
import moe.boundless.core.preferences.DataStoreTitleOverrides
import moe.boundless.core.preferences.DataStoreTrackAutomationPreferences
import moe.boundless.core.preferences.DataStoreUpdatesFeedPreferences
import moe.boundless.core.preferences.MemoryPreferencesStore
import moe.boundless.core.preferences.reader.DataStoreReaderPreferences
import moe.boundless.core.preferences.reader.DataStoreTextReplaceRules

/** The text as a JSON object, for the fixtures of the Dart stores. */
internal fun parse(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

/** The text of the string member [key]. */
internal fun JsonObject.str(key: String): String = (getValue(key) as JsonPrimitive).content

/**
 * Every real DataStore backed store and every adapter over them, on one in memory DataStore, so a test goes from a blob to the
 * store and back through the code a device runs.
 */
internal class BlobHarness(
    val store: MemoryPreferencesStore = MemoryPreferencesStore(),
    pin: DevicePin = DevicePin.None,
) {
    val retained: RetainedBlobs = StoredRetainedBlobs(DataStoreRetainedStorage(store), pin)
    val library = DataStoreLibraryPreferences(store)
    val history = DataStoreHistoryPreferences(store)
    val update = DataStoreLibraryUpdatePreferences(store)
    val search = DataStoreSearchPreferences(store)
    val nav = DataStoreNavLayoutPreferences(store)
    val seriesPage = DataStoreSeriesPagePreferences(store)
    val panorama = DataStoreCoverPanoramaPreferences(store)
    val migration = DataStoreMigrationPreferences(store)
    val chapters = DataStoreChapterListPreferences(store)
    val content = DataStoreContentPreferences(store)
    val libraryContent = DataStoreLibraryContentPreferences(store)
    val reader = DataStoreReaderPreferences(store)
    val replace = DataStoreTextReplaceRules(store, retained)
    val bookmarks = DataStoreChapterBookmarks(store, retained)
    val titleOverrides = DataStoreTitleOverrides(store, retained)
    val updatesFeed = DataStoreUpdatesFeedPreferences(store)
    val statistics = DataStoreStatisticsPreferences(store)
    val trackAutomation = DataStoreTrackAutomationPreferences(store)
    val downloads = DataStoreDownloadPreferences(store)
    val appLock = DataStoreAppLockPreferences(store)
    val parental = DataStoreParentalControlsPreferences(store)
    val safety = DataStoreSourceSafetyPreferences(store)

    val blobs: PreferenceBlobs =
        DefaultPreferenceBlobs(
            listOf(
                LibraryPreferencesBlob(library, retained),
                ChapterListPreferencesBlob(chapters, retained),
                HistoryPreferencesBlob(history, retained),
                SearchPreferencesBlob(search, retained),
                ReadingPreferencesBlob(reader, retained),
                TextReplaceRulesBlob(replace, retained),
                ChapterBookmarksBlob(bookmarks),
                TitleOverridesBlob(titleOverrides),
                UpdatesFeedPreferencesBlob(updatesFeed, retained),
                StatisticsPreferencesBlob(statistics, retained),
                TrackAutomationBlob(trackAutomation, retained),
                ContentSettingsBlob(content, libraryContent, retained),
                LibraryUpdatePreferencesBlob(update, retained),
                NavLayoutPreferencesBlob(nav, retained),
                SeriesPagePreferencesBlob(seriesPage, retained),
                CoverPanoramaPreferencesBlob(panorama, retained),
                MigrationPreferencesBlob(migration, retained),
                DownloadPreferencesBlob(downloads, retained),
                AppLockBlob(appLock, retained, pin),
                ParentalControlsBlob(parental, retained, pin),
                SourceSafetyBlob(safety, retained),
            ),
        )

    fun blob(key: String): PreferenceBlob = checkNotNull(blobs.blobFor(key)) { "no adapter for $key" }
}
