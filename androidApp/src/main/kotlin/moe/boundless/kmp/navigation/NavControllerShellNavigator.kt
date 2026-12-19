package moe.boundless.kmp.navigation

import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute

/**
 * The shell's back stack operations over a real [NavController]. Thin on purpose: what to do for each request is in
 * [ShellRequestPerformer], which a JVM test runs; what is left is the framework call.
 */
internal class NavControllerShellNavigator(
    private val navController: NavController,
) : ShellNavigator {
    override fun open(route: Any) {
        // The same page with the same arguments on top of itself is filtered, so a double tap on a card or a link that arrives twice
        // opens one page. A different title is a page of its own and stacks, as in the Flutter app. This is not launchSingleTop,
        // which would replace the page on top when only the arguments differ.
        if (navController.currentBackStackEntry?.isShowing(route) == true) return
        navController.navigate(route)
    }

    override fun popToTabs() {
        navController.popBackStack(TabsDest, inclusive = false)
    }

    override fun back() {
        // A second tap on back while the first pop is still animating would pop the screen below as well.
        if (navController.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) {
            navController.popBackStack()
        }
    }

    override fun replaceFront(route: Any) {
        val front = navController.currentBackStackEntry ?: return
        // The tab scaffold is the start destination and never leaves the stack; a page is replaced, the tabs are not.
        if (front.lifecycle.currentState != Lifecycle.State.RESUMED || front.destination.hasRoute<TabsDest>()) return
        if (navController.previousBackStackEntry?.isShowing(route) == true) {
            navController.popBackStack()
        } else {
            // One navigation that drops the front page and pushes the new one, so there is one transition and no flash of the page below.
            navController.navigate(route) { popUpTo(front.destination.id) { inclusive = true } }
        }
    }
}

/** Whether this entry is the page [route] names, arguments included. A route this shell does not push is never on top. */
private fun NavBackStackEntry.isShowing(route: Any): Boolean =
    when (route) {
        is SeriesDest -> destination.hasRoute<SeriesDest>() && toRoute<SeriesDest>() == route
        is MigrationDest -> destination.hasRoute<MigrationDest>() && toRoute<MigrationDest>() == route
        is CatalogueGridDest -> destination.hasRoute<CatalogueGridDest>() && toRoute<CatalogueGridDest>() == route
        is SourceBrowseDest -> destination.hasRoute<SourceBrowseDest>() && toRoute<SourceBrowseDest>() == route
        is SourcesDest -> destination.hasRoute<SourcesDest>() && toRoute<SourcesDest>() == route
        is RepoCatalogDest -> destination.hasRoute<RepoCatalogDest>() && toRoute<RepoCatalogDest>() == route
        is SourceSettingsDest -> destination.hasRoute<SourceSettingsDest>() && toRoute<SourceSettingsDest>() == route
        is ReaderDest -> destination.hasRoute<ReaderDest>() && toRoute<ReaderDest>() == route
        is CommentsDest -> destination.hasRoute<CommentsDest>() && toRoute<CommentsDest>() == route
        is ThreadCommentsDest -> destination.hasRoute<ThreadCommentsDest>() && toRoute<ThreadCommentsDest>() == route
        is ReadingSettingsDest -> destination.hasRoute<ReadingSettingsDest>() && toRoute<ReadingSettingsDest>() == route
        CategoriesDest -> destination.hasRoute<CategoriesDest>()
        LibraryUpdatesDest -> destination.hasRoute<LibraryUpdatesDest>()
        MergeDuplicatesDest -> destination.hasRoute<MergeDuplicatesDest>()
        MissingSourcesDest -> destination.hasRoute<MissingSourcesDest>()
        NavigationSettingsDest -> destination.hasRoute<NavigationSettingsDest>()
        AppearanceDest -> destination.hasRoute<AppearanceDest>()
        AccountSyncDest -> destination.hasRoute<AccountSyncDest>()
        ProfileDest -> destination.hasRoute<ProfileDest>()
        LeaderboardDest -> destination.hasRoute<LeaderboardDest>()
        CommunityDest -> destination.hasRoute<CommunityDest>()
        FriendRequestsDest -> destination.hasRoute<FriendRequestsDest>()
        FriendPrivacyDest -> destination.hasRoute<FriendPrivacyDest>()
        ShareInboxDest -> destination.hasRoute<ShareInboxDest>()
        DiscoverDest -> destination.hasRoute<DiscoverDest>()
        is ReaderProfileDest -> destination.hasRoute<ReaderProfileDest>() && toRoute<ReaderProfileDest>() == route
        is GuildDest -> destination.hasRoute<GuildDest>() && toRoute<GuildDest>() == route
        is GuildMembersDest -> destination.hasRoute<GuildMembersDest>() && toRoute<GuildMembersDest>() == route
        is GuildRequestsDest -> destination.hasRoute<GuildRequestsDest>() && toRoute<GuildRequestsDest>() == route
        is GuildRanksDest -> destination.hasRoute<GuildRanksDest>() && toRoute<GuildRanksDest>() == route
        is GuildSettingsDest -> destination.hasRoute<GuildSettingsDest>() && toRoute<GuildSettingsDest>() == route
        is GuildLookDest -> destination.hasRoute<GuildLookDest>() && toRoute<GuildLookDest>() == route
        ModerationDest -> destination.hasRoute<ModerationDest>()
        UpdatesDest -> destination.hasRoute<UpdatesDest>()
        UpcomingDest -> destination.hasRoute<UpcomingDest>()
        UpcomingSettingsDest -> destination.hasRoute<UpcomingSettingsDest>()
        StatsDest -> destination.hasRoute<StatsDest>()
        BackupDest -> destination.hasRoute<BackupDest>()
        TrackingDest -> destination.hasRoute<TrackingDest>()
        is TrackerLibraryDest -> destination.hasRoute<TrackerLibraryDest>() && toRoute<TrackerLibraryDest>() == route
        AppLockDest -> destination.hasRoute<AppLockDest>()
        ParentalControlsDest -> destination.hasRoute<ParentalControlsDest>()
        SourceSafetyDest -> destination.hasRoute<SourceSafetyDest>()
        ErrorLogDest -> destination.hasRoute<ErrorLogDest>()
        LanguageDest -> destination.hasRoute<LanguageDest>()
        LocalFilesDest -> destination.hasRoute<LocalFilesDest>()
        ServersDest -> destination.hasRoute<ServersDest>()
        StorageDest -> destination.hasRoute<StorageDest>()
        NotificationsDest -> destination.hasRoute<NotificationsDest>()
        PermissionsDest -> destination.hasRoute<PermissionsDest>()
        LibraryCardsDest -> destination.hasRoute<LibraryCardsDest>()
        CardBadgesDest -> destination.hasRoute<CardBadgesDest>()
        SeriesPageDest -> destination.hasRoute<SeriesPageDest>()
        NetworkDest -> destination.hasRoute<NetworkDest>()
        TranslationDest -> destination.hasRoute<TranslationDest>()
        TextReplaceDest -> destination.hasRoute<TextReplaceDest>()
        TextToSpeechDest -> destination.hasRoute<TextToSpeechDest>()
        DriveBackupDest -> destination.hasRoute<DriveBackupDest>()
        DownloadsFolderDest -> destination.hasRoute<DownloadsFolderDest>()
        BackgroundDest -> destination.hasRoute<BackgroundDest>()
        CoverPanoramaDest -> destination.hasRoute<CoverPanoramaDest>()
        SettingsSearchDest -> destination.hasRoute<SettingsSearchDest>()
        DownloadsDest -> destination.hasRoute<DownloadsDest>()
        DownloadQueueDest -> destination.hasRoute<DownloadQueueDest>()
        ContentSettingsDest -> destination.hasRoute<ContentSettingsDest>()
        SourcePreferencesDest -> destination.hasRoute<SourcePreferencesDest>()
        else -> false
    }
