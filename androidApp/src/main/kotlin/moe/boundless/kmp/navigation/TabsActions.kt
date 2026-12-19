package moe.boundless.kmp.navigation

import androidx.compose.runtime.Stable
import moe.boundless.core.common.SearchHandoff
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.feature.browse.catalog.CatalogOrder
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import org.koin.mp.KoinPlatform

/**
 * The lambdas the screens are given, in terms of the shell (design 12.1). A screen asks for a place and the shell maps it to a
 * route; a screen never touches a `NavController`. Every push goes through the [ShellNavigator], so it lands over the whole shell,
 * and the one action that sends the reader to a tab goes through the [performer], which pops the pushed pages first.
 */
@Stable
internal class TabsActions(
    private val navigator: ShellNavigator,
    private val performer: ShellRequestPerformer,
    private val searchHandoff: () -> SearchHandoff = { KoinPlatform.getKoin().get() },
) {
    /** A Browse tile or a Search source header: opens the source's browse screen. */
    fun openSource(sourceId: String) = navigator.open(SourceBrowseDest(sourceId))

    /** See all of the All Sources page: opens the catalogue grid with this order and tag. */
    fun openCatalogueGrid(
        order: CatalogOrder,
        tag: String,
    ) = navigator.open(CatalogueGridDest(order.name, tag))

    /** A title card: opens the title's page. */
    fun openSeries(series: SeriesRef) = navigator.open(series.toDest())

    /** The empty states of Browse and Search, and the More hub: opens the Sources page. */
    fun openSources() = navigator.open(SourcesDest())

    /** The Library menu: opens Manage Categories. */
    fun openCategories() = navigator.open(CategoriesDest)

    /** The migration page for the titles with these library keys, moving to the source [targetId]. */
    fun openMigration(
        titleKeys: List<String>,
        targetId: String,
        matchTarget: Boolean,
    ) = navigator.open(MigrationDest(titleKeys.joinToString("\n"), targetId, matchTarget))

    /** The Library banner: opens the Missing Sources page. */
    fun openMissingSources() = navigator.open(MissingSourcesDest)

    /** The Library menu: opens Merge Duplicates. */
    fun openMergeDuplicates() = navigator.open(MergeDuplicatesDest)

    /** The Library menu and the More hub: opens the Library Updates page. */
    fun openLibraryUpdates() = navigator.open(LibraryUpdatesDest)

    /** The More hub and the notice of the collapsed sidebar: opens the Navigation page. */
    fun openNavigationSettings() = navigator.open(NavigationSettingsDest)

    /** The More hub's Appearance row: opens the Appearance page. */
    fun openAppearance() = navigator.open(AppearanceDest)

    /** The More hub's Content row: opens the Content page. */
    fun openContentSettings() = navigator.open(ContentSettingsDest)

    /** The More hub's Source Preferences row: opens the Source Preferences page. */
    fun openSourcePreferences() = navigator.open(SourcePreferencesDest)

    /** The More hub's Account Sync row: opens the Account Sync page. */
    fun openAccountSync() = navigator.open(AccountSyncDest)

    /** The profile card at the top of the More hub: opens the Profile page. */
    fun openProfile() = navigator.open(ProfileDest)

    fun openLeaderboard() = navigator.open(LeaderboardDest)

    /** The More hub's Community row and a guild link: opens the Community home. */
    fun openCommunity() = navigator.open(CommunityDest)

    /** The Community home's requests row: opens the friend requests. */
    fun openFriendRequests() = navigator.open(FriendRequestsDest)

    /** The Friends segment's Shared With You row: opens the share inbox. */
    fun openShareInbox() = navigator.open(ShareInboxDest)

    /** A share card whose source is not installed: leaves [title] for the Search tab and shows it. */
    fun searchFor(title: String) {
        searchHandoff().request(title)
        performer.showTab(AppTab.Search)
    }

    /** The Community menu's privacy row: opens the friend privacy page. */
    fun openFriendPrivacy() = navigator.open(FriendPrivacyDest)

    /** A reader's name anywhere in Community: opens their card and the friend buttons. */
    fun openReader(dest: ReaderProfileDest) = navigator.open(dest)

    /** The Community menu's Discover row: opens the public guilds. */
    fun openDiscover() = navigator.open(DiscoverDest)

    /** A guild row, a board row or a link: opens the guild page. A null [slug] is the reader's own guild. */
    fun openGuild(slug: String?) = navigator.open(GuildDest(slug))

    fun openGuildMembers(slug: String) = navigator.open(GuildMembersDest(slug))

    fun openGuildRequests(slug: String) = navigator.open(GuildRequestsDest(slug))

    fun openGuildRanks(slug: String) = navigator.open(GuildRanksDest(slug))

    fun openGuildSettings(slug: String) = navigator.open(GuildSettingsDest(slug))

    fun openGuildLook(slug: String) = navigator.open(GuildLookDest(slug))

    /** The More hub's Recent Updates row and a link: opens the Updates page. */
    fun openUpdates() = navigator.open(UpdatesDest)

    /** The More hub's Upcoming Releases row and a link: opens the Upcoming page. */
    fun openUpcoming() = navigator.open(UpcomingDest)

    /** The Upcoming tab's tune button: opens the Upcoming settings. */
    fun openUpcomingSettings() = navigator.open(UpcomingSettingsDest)

    /** The More hub's Statistics row and a link: opens the Stats page. */
    fun openStats() = navigator.open(StatsDest)

    /** The More hub's Downloads row and a link: opens the Downloads page. */
    fun openDownloads() = navigator.open(DownloadsDest)

    /** The Downloads page's Download Queue row: opens the queue. */
    fun openDownloadQueue() = navigator.open(DownloadQueueDest)

    /** The More hub's Tracking row: opens the Tracking page. */
    fun openTracking() = navigator.open(TrackingDest)

    /** The Tracking page's Tracker Library row: opens the reader's list at [tracker]. */
    fun openTrackerLibrary(tracker: TrackerId) = navigator.open(TrackerLibraryDest(tracker.storedName))

    /** The More hub's Source Safety row: opens the Source Safety page. */
    fun openSourceSafety() = navigator.open(SourceSafetyDest)

    /** The More hub's Local Files row: opens the Local Files page. */
    fun openLocalFiles() = navigator.open(LocalFilesDest)

    fun openServers() = navigator.open(ServersDest)

    /** The Local Files page's Storage row: opens the Storage page. */
    fun openStorage() = navigator.open(StorageDest)

    /** The More hub's Notifications row: opens the Notifications page. */
    fun openNotifications() = navigator.open(NotificationsDest)

    /** The More hub's Permissions row: opens the Permissions page. */
    fun openPermissions() = navigator.open(PermissionsDest)

    /** The Appearance page's Library Cards row: opens the Library Cards page. */
    fun openLibraryCards() = navigator.open(LibraryCardsDest)

    /** The Appearance page's Card Badges row: opens the Card Badges page. */
    fun openCardBadges() = navigator.open(CardBadgesDest)

    /** The Appearance page's Series Page row: opens the Series Page page. */
    fun openSeriesPage() = navigator.open(SeriesPageDest)

    /** The More hub's Network row: opens the Network page. */
    fun openNetwork() = navigator.open(NetworkDest)

    /** The More hub's Live Translation row: opens the Live Translation page. */
    fun openTranslation() = navigator.open(TranslationDest)

    /** The Novels reading settings' Text Replacement row, and the reader sheet's Manage Rules: opens the Text Replacement page. */
    fun openTextReplace() = navigator.open(TextReplaceDest)

    /** The More hub's Text to Speech row: opens the Text to Speech page. */
    fun openTextToSpeech() = navigator.open(TextToSpeechDest)

    /** The More hub's Google Drive Backup row: opens the Google Drive backup page. */
    fun openDriveBackup() = navigator.open(DriveBackupDest)

    /** The Downloads page's Download Location row. */
    fun openDownloadsFolder() = navigator.open(DownloadsFolderDest)

    /** The Appearance page's Background row: opens the Background page. */
    fun openBackground() = navigator.open(BackgroundDest)

    /** The Appearance page's Cover Panorama row: opens the Cover Panorama page. */
    fun openCoverPanorama() = navigator.open(CoverPanoramaDest)

    /** The More hub's search action: opens the Search Settings page. */
    fun openSettingsSearch() = navigator.open(SettingsSearchDest)

    /** The More hub's Error Log row: opens the Error Log page. */
    fun openErrorLog() = navigator.open(ErrorLogDest)

    fun openLanguage() = navigator.open(LanguageDest)

    /** The More hub's Parental Controls row: opens the Parental Controls page. */
    fun openParentalControls() = navigator.open(ParentalControlsDest)

    /** The More hub's App Lock row: opens the App Lock page. */
    fun openAppLock() = navigator.open(AppLockDest)

    /** The More hub's Backup and Restore row: opens the Backup page. */
    fun openBackup() = navigator.open(BackupDest)

    /** The Account page's Moderation card, shown to the creator: opens the moderation panel. */
    fun openModeration() = navigator.open(ModerationDest)

    /** A repository row: opens its catalog. */
    fun openRepo(url: String) = navigator.open(RepoCatalogDest(url))

    /** An installed source's settings action. */
    fun openSourceSettings(sourceId: String) = navigator.open(SourceSettingsDest(sourceId))

    /** The back arrow of a pushed page. */
    fun back() = navigator.back()

    /** The catalog hint's Open Settings: pops every pushed page, then shows [tab]. A bare select would change nothing in front. */
    fun showTab(tab: AppTab) = performer.showTab(tab)

    /** A chapter row, a history row, a Library resume or a link: pushes the reader on [chapter] over whatever is in front. */
    fun openChapter(chapter: ChapterRef) = navigator.open(chapter.toDest())

    /** The More hub's Reading row, and the reader's own settings button: pushes the Reading settings page on [kind]. */
    fun openReadingSettings(kind: ReadingSettingsKind) = navigator.open(kind.toDest())

    /** The reader's comments button: pushes the comments of the chapter's title over the reader, with that chapter on offer. */
    fun openComments(chapter: ChapterRef) = navigator.open(chapter.toCommentsDest())

    /** The Sources sheet of a title's page: shows another source's copy of the title in place of the page in front. */
    fun replaceSeries(series: SeriesRef) = navigator.replaceFront(series.toDest())

    /** The reader's series action: leaves the reader and shows the title's page, unless that page is already the one below. */
    fun leaveReaderForSeries(series: SeriesRef) = navigator.replaceFront(series.toDest())
}
