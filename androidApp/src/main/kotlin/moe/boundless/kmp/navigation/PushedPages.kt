package moe.boundless.kmp.navigation

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.feature.browse.catalog.CatalogOrder
import moe.boundless.kmp.browse.SourceBrowseRoute
import moe.boundless.kmp.browse.catalog.CatalogueGridRoute
import moe.boundless.kmp.comments.ChapterCommentsRoute
import moe.boundless.kmp.comments.ThreadCommentsRoute
import moe.boundless.kmp.library.CategoriesRoute
import moe.boundless.kmp.library.LibraryUpdatesRoute
import moe.boundless.kmp.library.duplicates.MergeDuplicatesRoute
import moe.boundless.kmp.library.migration.MigrationRoute
import moe.boundless.kmp.library.missing.MissingSourcesRoute
import moe.boundless.kmp.navsettings.NavigationSettingsRoute
import moe.boundless.kmp.reader.ReaderRoute
import moe.boundless.kmp.reader.settings.ReadingSettingsRoute
import moe.boundless.kmp.reader.wiring.ReaderNavigation
import moe.boundless.kmp.reader.wiring.ReaderSavedChapter
import moe.boundless.kmp.series.SeriesRoute
import moe.boundless.kmp.settings.LanguageRoute
import moe.boundless.kmp.settings.account.AccountPageMode
import moe.boundless.kmp.settings.account.AccountSyncRoute
import moe.boundless.kmp.settings.appearance.AppearanceRoute
import moe.boundless.kmp.settings.applock.AppLockRoute
import moe.boundless.kmp.settings.background.BackgroundRoute
import moe.boundless.kmp.settings.backup.BackupRoute
import moe.boundless.kmp.settings.cards.CardBadgesRoute
import moe.boundless.kmp.settings.cards.LibraryCardsRoute
import moe.boundless.kmp.settings.content.ContentSettingsRoute
import moe.boundless.kmp.settings.downloads.DownloadQueueRoute
import moe.boundless.kmp.settings.downloads.DownloadsFolderRoute
import moe.boundless.kmp.settings.downloads.DownloadsRoute
import moe.boundless.kmp.settings.downloads.LocalOpenDownloadsFolder
import moe.boundless.kmp.settings.drive.DriveBackupRoute
import moe.boundless.kmp.settings.errorlog.ErrorLogRoute
import moe.boundless.kmp.settings.leaderboard.LeaderboardRoute
import moe.boundless.kmp.settings.local.LocalFilesRoute
import moe.boundless.kmp.settings.moderation.ModerationRoute
import moe.boundless.kmp.settings.network.NetworkRoute
import moe.boundless.kmp.settings.notifications.NotificationsRoute
import moe.boundless.kmp.settings.panorama.CoverPanoramaRoute
import moe.boundless.kmp.settings.parental.ParentalControlsRoute
import moe.boundless.kmp.settings.permissions.PermissionsRoute
import moe.boundless.kmp.settings.safety.SourceSafetyRoute
import moe.boundless.kmp.settings.search.SettingsSearchRoute
import moe.boundless.kmp.settings.series.SeriesPageRoute
import moe.boundless.kmp.settings.servers.ServersRoute
import moe.boundless.kmp.settings.sourceprefs.SourcePreferencesRoute
import moe.boundless.kmp.settings.storage.StorageRoute
import moe.boundless.kmp.settings.textreplace.TextReplaceRoute
import moe.boundless.kmp.settings.tracking.TrackerLibraryRoute
import moe.boundless.kmp.settings.tracking.TrackingRoute
import moe.boundless.kmp.settings.translation.TranslationRoute
import moe.boundless.kmp.settings.tts.TextToSpeechRoute
import moe.boundless.kmp.sources.RepoCatalogRoute
import moe.boundless.kmp.sources.SourceSettingsRoute
import moe.boundless.kmp.sources.SourcesRoute
import moe.boundless.kmp.tabs.StatsRoute
import moe.boundless.kmp.tabs.UpcomingRoute
import moe.boundless.kmp.tabs.UpcomingSettingsRoute
import moe.boundless.kmp.tabs.UpdatesRoute

/**
 * The pages pushed over the tabs (design 12.1), every one a sibling of the tab scaffold so it covers the bar and the sidebar. A
 * destination calls the screen's route and maps its lambdas to [actions]; it knows no `NavController`. The tab scaffold itself is
 * declared in `AppShell`, next to the effects that must outlive these pages.
 */
internal fun NavGraphBuilder.pushedPages(actions: TabsActions) {
    communityPages(actions)
    composable<SeriesDest> { entry ->
        val dest = entry.toRoute<SeriesDest>()
        CompositionLocalProvider(LocalSeriesFlightKey provides coverFlightKey(dest.sourceId, dest.mangaId)) {
            SeriesRoute(
                series = dest.toRef(),
                onBack = actions::back,
                onOpenChapter = actions::openChapter,
                onOpenTracking = actions::openTracking,
                onOpenMigration = { keys, targetId -> actions.openMigration(keys, targetId, matchTarget = false) },
                onOpenSource = actions::replaceSeries,
                onOpenReader = actions::openReader,
            )
        }
    }
    composable<SourceBrowseDest> { entry ->
        val dest = entry.toRoute<SourceBrowseDest>()
        SourceBrowseRoute(sourceId = dest.sourceId, onBack = actions::back, onOpenSeries = actions::openSeries)
    }
    composable<CatalogueGridDest> { entry ->
        val dest = entry.toRoute<CatalogueGridDest>()
        CatalogueGridRoute(
            order = CatalogOrder.entries.firstOrNull { it.name == dest.order } ?: CatalogOrder.Latest,
            tag = dest.tag,
            onBack = actions::back,
            onOpenSeries = actions::openSeries,
        )
    }
    composable<CategoriesDest> {
        CategoriesRoute(onBack = actions::back)
    }
    composable<LibraryUpdatesDest> {
        LibraryUpdatesRoute(onBack = actions::back)
    }
    composable<MissingSourcesDest> {
        MissingSourcesRoute(
            onBack = actions::back,
            onOpenSources = actions::openSources,
            onOpenMigration = { keys, targetId -> actions.openMigration(keys, targetId, matchTarget = false) },
        )
    }
    composable<MergeDuplicatesDest> {
        MergeDuplicatesRoute(onBack = actions::back)
    }
    composable<SourcesDest> { entry ->
        val dest = entry.toRoute<SourcesDest>()
        SourcesRoute(
            onBack = actions::back,
            prefillRepoUrl = dest.prefillRepoUrl,
            onOpenRepo = actions::openRepo,
            onOpenSourceSettings = actions::openSourceSettings,
        )
    }
    composable<RepoCatalogDest> { entry ->
        val dest = entry.toRoute<RepoCatalogDest>()
        // Open Settings pops every pushed page and then shows More, so it works from More and from Browse alike.
        RepoCatalogRoute(repoUrl = dest.url, onBack = actions::back, onOpenSettings = { actions.showTab(AppTab.More) })
    }
    composable<SourceSettingsDest> { entry ->
        val dest = entry.toRoute<SourceSettingsDest>()
        SourceSettingsRoute(sourceId = dest.sourceId, onClose = actions::back)
    }
    composable<NavigationSettingsDest> {
        NavigationSettingsRoute(onBack = actions::back)
    }
    composable<AppearanceDest> {
        AppearanceRoute(
            onBack = actions::back,
            onOpenLibraryCards = actions::openLibraryCards,
            onOpenCardBadges = actions::openCardBadges,
            onOpenSeriesPage = actions::openSeriesPage,
        )
    }
    composable<MigrationDest> { entry ->
        val route = entry.toRoute<MigrationDest>()
        MigrationRoute(
            titleKeys = route.titleKeys.split('\n').filter { it.isNotBlank() },
            targetId = route.targetId,
            matchTarget = route.matchTarget,
            onBack = actions::back,
        )
    }
    composable<AccountSyncDest> {
        AccountSyncRoute(mode = AccountPageMode.Sync, onBack = actions::back, onOpenProfile = actions::openProfile)
    }
    composable<ProfileDest> {
        AccountSyncRoute(mode = AccountPageMode.Profile, onBack = actions::back, onOpenModeration = actions::openModeration)
    }
    composable<LeaderboardDest> {
        LeaderboardRoute(onBack = actions::back)
    }
    composable<ModerationDest> {
        ModerationRoute(onBack = actions::back)
    }
    composable<UpdatesDest> {
        UpdatesRoute(onOpenSeries = actions::openSeries, onBack = actions::back)
    }
    composable<UpcomingDest> {
        UpcomingRoute(onOpenSeries = actions::openSeries, onOpenSettings = actions::openUpcomingSettings, onBack = actions::back)
    }
    composable<UpcomingSettingsDest> {
        UpcomingSettingsRoute(onBack = actions::back)
    }
    composable<StatsDest> {
        StatsRoute(onOpenSeries = actions::openSeries, onOpenLeaderboard = actions::openLeaderboard, onBack = actions::back)
    }
    composable<DownloadsDest> {
        androidx.compose.runtime.CompositionLocalProvider(LocalOpenDownloadsFolder provides actions::openDownloadsFolder) {
            DownloadsRoute(onBack = actions::back, onOpenQueue = actions::openDownloadQueue, onOpenSeries = actions::openSeries)
        }
    }
    composable<DownloadsFolderDest> {
        DownloadsFolderRoute(onBack = actions::back)
    }
    composable<DownloadQueueDest> {
        DownloadQueueRoute(onBack = actions::back, onOpenSeries = actions::openSeries)
    }
    composable<TrackingDest> {
        TrackingRoute(onBack = actions::back, onOpenAccount = actions::openAccountSync, onOpenLibrary = actions::openTrackerLibrary)
    }
    composable<TrackerLibraryDest> { entry ->
        val tracker = TrackerId.of(entry.toRoute<TrackerLibraryDest>().tracker)
        if (tracker != null) {
            TrackerLibraryRoute(
                tracker = tracker,
                onBack = actions::back,
                onOpenSeries = actions::openSeries,
                onShowSearch = { actions.showTab(AppTab.Search) },
            )
        }
    }
    composable<SourceSafetyDest> {
        SourceSafetyRoute(onBack = actions::back)
    }
    composable<ErrorLogDest> {
        ErrorLogRoute(onBack = actions::back)
    }
    composable<LanguageDest> {
        LanguageRoute(onBack = actions::back)
    }
    composable<LocalFilesDest> {
        LocalFilesRoute(onBack = actions::back, onOpenSeries = actions::openSeries, onOpenStorage = actions::openStorage)
    }
    composable<ServersDest> {
        ServersRoute(onBack = actions::back)
    }
    composable<StorageDest> {
        StorageRoute(onBack = actions::back)
    }
    composable<LibraryCardsDest> {
        LibraryCardsRoute(onBack = actions::back)
    }
    composable<CardBadgesDest> {
        CardBadgesRoute(onBack = actions::back)
    }
    composable<SeriesPageDest> {
        SeriesPageRoute(onBack = actions::back)
    }
    composable<NetworkDest> {
        NetworkRoute(onBack = actions::back)
    }
    composable<TranslationDest> {
        TranslationRoute(onBack = actions::back)
    }
    composable<DriveBackupDest> {
        DriveBackupRoute(onBack = actions::back)
    }
    composable<TextToSpeechDest> {
        TextToSpeechRoute(onBack = actions::back)
    }
    composable<TextReplaceDest> {
        TextReplaceRoute(onBack = actions::back)
    }
    composable<BackgroundDest> {
        BackgroundRoute(onBack = actions::back)
    }
    composable<CoverPanoramaDest> {
        CoverPanoramaRoute(onBack = actions::back)
    }
    composable<NotificationsDest> {
        NotificationsRoute(onBack = actions::back)
    }
    composable<PermissionsDest> {
        PermissionsRoute(onBack = actions::back, onOpenDownloadsFolder = actions::openDownloadsFolder)
    }
    composable<SettingsSearchDest> {
        SettingsSearchRoute(onBack = actions::back, onOpen = actions::openSettings)
    }
    composable<ParentalControlsDest> {
        ParentalControlsRoute(onBack = actions::back)
    }
    composable<AppLockDest> {
        AppLockRoute(onBack = actions::back)
    }
    composable<BackupDest> {
        BackupRoute(onBack = actions::back)
    }
    composable<ContentSettingsDest> {
        ContentSettingsRoute(onBack = actions::back)
    }
    composable<SourcePreferencesDest> {
        SourcePreferencesRoute(onBack = actions::back)
    }
    composable<ReaderDest> { entry ->
        val dest = entry.toRoute<ReaderDest>()
        // The entry's saved state keeps the chapter reached, so a process death returns to it and not to the one opened first.
        val saved = remember(entry) { ReaderSavedChapter(entry.savedStateHandle) }
        val navigation = remember(actions) { ReaderNavigation.over(actions) }
        ReaderRoute(chapter = dest.toRef(), saved = saved, navigation = navigation)
    }
    composable<CommentsDest> { entry ->
        val dest = entry.toRoute<CommentsDest>()
        ChapterCommentsRoute(chapter = dest.toRef(), onBack = actions::back)
    }
    composable<ThreadCommentsDest> { entry ->
        ThreadCommentsRoute(threadId = entry.toRoute<ThreadCommentsDest>().threadId, onBack = actions::back)
    }
    composable<ReadingSettingsDest> { entry ->
        val dest = entry.toRoute<ReadingSettingsDest>()
        ReadingSettingsRoute(kind = dest.toKind(), onBack = actions::back, onOpenTextReplace = actions::openTextReplace)
    }
}
