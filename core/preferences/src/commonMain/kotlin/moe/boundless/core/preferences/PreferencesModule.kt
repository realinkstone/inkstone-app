package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import moe.boundless.core.common.DispatcherProvider
import okio.FileSystem
import okio.Path.Companion.toPath
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.module
import kotlin.time.Clock

/** Supplies the directory the preferences file lives in, one per platform. */
public expect val preferencesPlatformModule: Module

/** Qualifier for the directory path string that the platform module provides. */
internal val PreferencesDirectory = named("preferencesDirectory")

/** Whether a series page opens with its synopsis expanded when the reader has not chosen: the Mac only. */
internal val SynopsisExpandsByDefault = named("synopsisExpandsByDefault")

private const val PREFERENCES_FILE = "app.preferences_pb"

/** Binds the DataStore and every preference store of the app. */
public val preferencesModule: Module =
    module {
        includes(preferencesPlatformModule, preferenceBlobsModule)
        single<DataStore<Preferences>> {
            val directory: String = get(PreferencesDirectory)
            PreferenceDataStoreFactory.createWithPath(produceFile = { "$directory/$PREFERENCES_FILE".toPath() })
        }
        single<AppPreferences> { DataStoreAppPreferences(get()) }
        single { AppFiles(get<String>(PreferencesDirectory)) }
        single<CustomCovers> {
            val directory: String = get(PreferencesDirectory)
            val clock: Clock = get()
            FileCustomCovers(
                store = get(),
                root = "$directory/custom_covers".toPath(),
                fileSystem = FileSystem.SYSTEM,
                io = get<DispatcherProvider>().io,
                clock = { clock.now().toEpochMilliseconds() },
            )
        }
        single<ContentPreferences> { DataStoreContentPreferences(get()) }
        single<ChapterListPreferences> { DataStoreChapterListPreferences(get()) }
        single<NavLayoutPreferences> { DataStoreNavLayoutPreferences(get()) }
        single<NavBarStylePreferences> { DataStoreNavBarStylePreferences(get()) }
        single<AppLanguagePreferences> { DataStoreAppLanguagePreferences(get()) }
        single<AppearancePreferences> { DataStoreAppearancePreferences(get()) }
        single<SidebarPreferences> { DataStoreSidebarPreferences(get()) }
        single<FrameRatePreferences> { DataStoreFrameRatePreferences(get()) }
        single<SearchPreferences> { DataStoreSearchPreferences(get()) }
        single<SearchHistory> { DataStoreSearchHistory(get()) }
        single<LibraryPreferences> { DataStoreLibraryPreferences(get()) }
        single<HistoryPreferences> { DataStoreHistoryPreferences(get()) }
        single<UpdatesFeedPreferences> { DataStoreUpdatesFeedPreferences(get()) }
        single<StatisticsPreferences> { DataStoreStatisticsPreferences(get()) }
        single<TrackAutomationPreferences> { DataStoreTrackAutomationPreferences(get()) }
        single<LibraryUpdatePreferences> { DataStoreLibraryUpdatePreferences(get()) }
        // The Library follows the Content settings page, which has no row of its own for it (see FollowingLibraryContentPreferences).
        single<LibraryContentPreferences> { FollowingLibraryContentPreferences(DataStoreLibraryContentPreferences(get()), get()) }
        single<UpcomingPreferences> { DataStoreUpcomingPreferences(get()) }
        single<DownloadPreferences> { DataStoreDownloadPreferences(get()) }
        single<AppLockPreferences> { DataStoreAppLockPreferences(get()) }
        single<ParentalControlsPreferences> { DataStoreParentalControlsPreferences(get()) }
        single<SourceSafetyPreferences> { DataStoreSourceSafetyPreferences(get()) }
        single<ReadingCachePreferences> { DataStoreReadingCachePreferences(get()) }
        single<ReminderPreferences> { DataStoreReminderPreferences(get()) }
        single<PushPreferences> { DataStorePushPreferences(get()) }
        single<FlutterImportPreferences> { DataStoreFlutterImportPreferences(get()) }
        single<NetworkPreferences> { DataStoreNetworkPreferences(get()) }
        single { AssumeOnline(get(), get()) }
        single<UpdatePreferences> { DataStoreUpdatePreferences(get()) }
        single<DiscordPresencePreferences> { DataStoreDiscordPresencePreferences(get()) }
        single<ICloudPreferences> { DataStoreICloudPreferences(get()) }
        single<DriveBackupPreferences> { DataStoreDriveBackupPreferences(get()) }
        single<DriveAutoBackupPreferences> { DataStoreDriveAutoBackupPreferences(get()) }
        single<AccountSyncPreferences> { DataStoreAccountSyncPreferences(get()) }
        single<TranslationPreferences> { DataStoreTranslationPreferences(get()) }
        single<CoverPanoramaPreferences> { DataStoreCoverPanoramaPreferences(get()) }
        single<MigrationPreferences> { DataStoreMigrationPreferences(get()) }
        single<SeriesPagePreferences> { DataStoreSeriesPagePreferences(get(), get<Boolean>(SynopsisExpandsByDefault)) }
    }
