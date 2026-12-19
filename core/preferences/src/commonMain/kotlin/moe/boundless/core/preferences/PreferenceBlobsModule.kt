package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import moe.boundless.core.preferences.backup.AppLockBlob
import moe.boundless.core.preferences.backup.AppThemeBlob
import moe.boundless.core.preferences.backup.BackupSchedulePreferences
import moe.boundless.core.preferences.backup.ChapterBookmarksBlob
import moe.boundless.core.preferences.backup.ChapterListPreferencesBlob
import moe.boundless.core.preferences.backup.ContentSettingsBlob
import moe.boundless.core.preferences.backup.CoverPanoramaPreferencesBlob
import moe.boundless.core.preferences.backup.DataStoreBackupSchedulePreferences
import moe.boundless.core.preferences.backup.DataStoreRetainedStorage
import moe.boundless.core.preferences.backup.DefaultPreferenceBlobs
import moe.boundless.core.preferences.backup.DevicePin
import moe.boundless.core.preferences.backup.DownloadPreferencesBlob
import moe.boundless.core.preferences.backup.HistoryPreferencesBlob
import moe.boundless.core.preferences.backup.LibraryPreferencesBlob
import moe.boundless.core.preferences.backup.LibraryUpdatePreferencesBlob
import moe.boundless.core.preferences.backup.MigrationPreferencesBlob
import moe.boundless.core.preferences.backup.NavLayoutPreferencesBlob
import moe.boundless.core.preferences.backup.ParentalControlsBlob
import moe.boundless.core.preferences.backup.PreferenceBlobs
import moe.boundless.core.preferences.backup.ReadingPreferencesBlob
import moe.boundless.core.preferences.backup.RetainedBlobs
import moe.boundless.core.preferences.backup.SearchPreferencesBlob
import moe.boundless.core.preferences.backup.SeriesPagePreferencesBlob
import moe.boundless.core.preferences.backup.SourceSafetyBlob
import moe.boundless.core.preferences.backup.StatisticsPreferencesBlob
import moe.boundless.core.preferences.backup.StoredRetainedBlobs
import moe.boundless.core.preferences.backup.TextReplaceRulesBlob
import moe.boundless.core.preferences.backup.TitleOverridesBlob
import moe.boundless.core.preferences.backup.TrackAutomationBlob
import moe.boundless.core.preferences.backup.UpdatesFeedPreferencesBlob
import moe.boundless.core.preferences.reader.DataStorePronunciationDictionary
import moe.boundless.core.preferences.reader.DataStoreTextReplaceRules
import moe.boundless.core.preferences.reader.DataStoreTtsSettingsStore
import moe.boundless.core.preferences.reader.PronunciationDictionary
import moe.boundless.core.preferences.reader.ReaderPreferences
import moe.boundless.core.preferences.reader.TextReplaceRules
import moe.boundless.core.preferences.reader.TextReplaceRunner
import moe.boundless.core.preferences.reader.TtsSettingsStore
import moe.boundless.core.preferences.reader.readerPreferencesModule
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Binds the backup side of the preferences: the preference blob adapters, the retained blobs and the Automatic Backup settings,
 * all over the DataStore and the stores `preferencesModule` binds. It lists [readerPreferencesModule] because the reading
 * adapter needs [ReaderPreferences]; Koin loads a module once however many modules list it.
 */
internal val preferenceBlobsModule: Module =
    module {
        includes(readerPreferencesModule)
        // The lock slice binds the DevicePin that answers whether this device has a PIN; a build without it has none.
        single<RetainedBlobs> {
            val store: DataStore<Preferences> = get()
            StoredRetainedBlobs(DataStoreRetainedStorage(store), getOrNull<DevicePin>() ?: DevicePin.None)
        }
        // Here and not in the reader module because the rules take over what a restore left in the retained blobs.
        single<TextReplaceRules> { DataStoreTextReplaceRules(get(), get()) }
        single { TextReplaceRunner(get(), get(), get()) }
        single<PronunciationDictionary> { DataStorePronunciationDictionary(get()) }
        single<TtsSettingsStore> { DataStoreTtsSettingsStore(get()) }
        single<ChapterBookmarks> { DataStoreChapterBookmarks(get(), get()) }
        single<TitleOverrideStore> { DataStoreTitleOverrides(get(), get()) }
        single<BackupSchedulePreferences> { DataStoreBackupSchedulePreferences(get()) }
        single<PreferenceBlobs> {
            val retained: RetainedBlobs = get()
            DefaultPreferenceBlobs(
                listOf(
                    LibraryPreferencesBlob(get(), retained),
                    ChapterListPreferencesBlob(get(), retained),
                    HistoryPreferencesBlob(get(), retained),
                    SearchPreferencesBlob(get(), retained),
                    ReadingPreferencesBlob(get(), retained),
                    TextReplaceRulesBlob(get(), retained),
                    ChapterBookmarksBlob(get()),
                    TitleOverridesBlob(get()),
                    UpdatesFeedPreferencesBlob(get(), retained),
                    StatisticsPreferencesBlob(get(), retained),
                    TrackAutomationBlob(get(), retained),
                    ContentSettingsBlob(get(), get(), retained),
                    LibraryUpdatePreferencesBlob(get(), retained),
                    NavLayoutPreferencesBlob(get(), retained),
                    SeriesPagePreferencesBlob(get(), retained),
                    CoverPanoramaPreferencesBlob(get(), retained),
                    MigrationPreferencesBlob(get(), retained),
                    AppThemeBlob(get(), retained),
                    DownloadPreferencesBlob(get(), retained),
                    AppLockBlob(get(), retained, getOrNull<DevicePin>() ?: DevicePin.None),
                    ParentalControlsBlob(get(), retained, getOrNull<DevicePin>() ?: DevicePin.None),
                    SourceSafetyBlob(get(), retained),
                ),
            )
        }
    }
