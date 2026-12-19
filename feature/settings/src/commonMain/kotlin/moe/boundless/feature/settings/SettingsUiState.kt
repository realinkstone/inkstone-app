package moe.boundless.feature.settings

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating

/**
 * The content part of Settings. The three actions are what the reader chose; the two locked flags say that a floor holds
 * whatever is chosen, so the view can disable the picker and say why instead of pretending the choice is in force.
 */
public data class ContentSection(
    val unknownAction: ContentAction = ContentAction.Show,
    val matureAction: ContentAction = ContentAction.Blur,
    val restrictedAction: ContentAction = ContentAction.Hide,
    /** Mature titles stay hidden until the reader signs in, whatever [matureAction] says. */
    val matureLocked: Boolean = true,
    /** Restricted titles stay hidden until restricted content is unlocked, whatever [restrictedAction] says. */
    val restrictedLocked: Boolean = true,
    val showAdultSources: Boolean = false,
    /** Whether the switch for adult sources can change anything: only once restricted content is unlocked. */
    val canShowAdultSources: Boolean = false,
)

/** The sources part of Settings. */
public data class SourcesSection(
    val autoUpdateOnLaunch: Boolean = true,
    /** "Clear saved logins and browser data" is running. */
    val isClearingLogins: Boolean = false,
)

/**
 * A row of the More hub that opens a page of its own. The hub is the Settings tab (the Flutter More tab): the installed
 * sources, the repository catalog and the per source settings are pages reached from it, not tabs.
 */
public enum class SettingsRow {
    /** The installed sources and repositories (the Sources page). */
    Sources,

    /** Which tabs the shell shows, their order and the sidebar (the Navigation page). */
    Navigation,

    /** Auto-check, notifications and the shelves to check (the Library Updates page). */
    LibraryUpdates,

    /** Accent, display, Normal or Liquid Glass, and the interface font (the Appearance page). */
    Appearance,

    /** Signing in to boundless.moe, the profile and, later, syncing the library (the Account Sync page). */
    AccountSync,

    /** The titles that gained chapters (the Recent Updates page). */
    RecentUpdates,

    /** When the next chapters are due (the Upcoming Releases page). */
    Upcoming,

    /** Time read, streaks and habits (the Statistics page). */
    Statistics,

    /** Exporting, importing and automatic backups (the Backup and Restore page). */
    Backup,

    /** The titles the reader imported from files, and importing more (the Local Files page). */
    LocalFiles,

    /** The servers the reader hosts and reads from, such as Komga (the Servers page). */
    Servers,

    /** Offline chapters, the queue and the storage they take (the Downloads page). */
    Downloads,

    /** The trackers the reader connects, to sync progress and scores (the Tracking page). */
    Tracking,

    /** The lock that keeps anyone from opening the app (the App Lock page). */
    AppLock,

    /** The reading-hours window and genre blocklist behind a PIN (the Parental Controls page). */
    ParentalControls,

    /** What the outward surfaces and the Library hide, and incognito (the Source Safety page). */
    SourceSafety,

    /** The problems the app recorded, to share with support (the Error Log page). */
    ErrorLog,

    /** Push notifications, the system's permission and the two reading reminders (the Notifications page). */
    Notifications,

    /** The connection test and Sync Only on Wi-Fi (the Network page). */
    Network,

    /** The languages comics and novels are translated into and the packs on the device (the Live Translation page). */
    Translation,

    /** What the system lets the app do, and where to allow it (the Permissions page). */
    Permissions,
}

/** Where the More hub asks the navigation layer to go. Each is a page pushed over the tabs. */
public sealed interface SettingsDestination {
    /** The Sources page. */
    public data object Sources : SettingsDestination

    /** The Navigation page. */
    public data object Navigation : SettingsDestination

    /** The Library Updates page. */
    public data object LibraryUpdates : SettingsDestination

    /** The Appearance page. */
    public data object Appearance : SettingsDestination

    /** The Account Sync page. */
    public data object AccountSync : SettingsDestination

    /** The Recent Updates page. */
    public data object RecentUpdates : SettingsDestination

    /** The Upcoming Releases page. */
    public data object Upcoming : SettingsDestination

    /** The Statistics page. */
    public data object Statistics : SettingsDestination

    /** The Backup and Restore page. */
    public data object Backup : SettingsDestination

    /** The Local Files page. */
    public data object LocalFiles : SettingsDestination

    /** The Servers page. */
    public data object Servers : SettingsDestination

    /** The Storage page: what the app keeps on this device, and the Reading Cache limit. */
    public data object Storage : SettingsDestination

    /** The Downloads page. */
    public data object Downloads : SettingsDestination

    /** The Tracking page. */
    public data object Tracking : SettingsDestination

    /** The App Lock page. */
    public data object AppLock : SettingsDestination

    /** The Parental Controls page. */
    public data object ParentalControls : SettingsDestination

    /** The Source Safety page. */
    public data object SourceSafety : SettingsDestination

    /** The Live Translation page. */
    public data object Translation : SettingsDestination

    /** The Text Replacement page: find and replace rules for novel text. Reached from Reading settings and from search. */
    public data object TextReplace : SettingsDestination

    /** The Notifications page. */
    public data object Notifications : SettingsDestination

    /** The Permissions page: what the system lets the app do, with the way to allow it. */
    public data object Permissions : SettingsDestination

    /** The Library Cards page, from Appearance: how Library titles are laid out and what a card says about progress. */
    public data object LibraryCards : SettingsDestination

    /** The Card Badges page, from Appearance: which badges a cover carries and where each sits. */
    public data object CardBadges : SettingsDestination

    /** The Network page: the connection test and Sync Only on Wi-Fi. */
    public data object Network : SettingsDestination

    /** The Background page, from Appearance: library artwork behind the glass. */
    public data object Background : SettingsDestination

    /** The Cover Panorama page, from Appearance: a large softly blurred cover behind series pages that can drift. */
    public data object CoverPanorama : SettingsDestination

    /** The Series Page page, from Appearance: the cover banner behind a title's Info page, the synopsis and which page a title opens on. */
    public data object SeriesPage : SettingsDestination

    /** The Error Log page. */
    public data object ErrorLog : SettingsDestination

    /** The Content page: how titles of each rating are shown. Reached from search; the hub has its own row. */
    public data object Content : SettingsDestination

    /** The Source Preferences page. Reached from search; the hub has its own row. */
    public data object SourcePreferences : SettingsDestination

    /** The Download Queue page. Reached from search. */
    public data object DownloadQueue : SettingsDestination

    /** The Upcoming settings page. Reached from search. */
    public data object UpcomingSettings : SettingsDestination

    /** The Reading settings page on [tab]. Reached from search; the hub has its own row. */
    public data class ReadingSettings(
        val tab: ReadingTab,
    ) : SettingsDestination
}

/** Which tab of the Reading settings page a search result opens on. */
public enum class ReadingTab {
    /** What comics and novels share. */
    General,
    Comics,
    Novels,
}

/** Everything the Settings tab shows. */
public data class SettingsUiState(
    val content: ContentSection = ContentSection(),
    val sources: SourcesSection = SourcesSection(),
    val isLoaded: Boolean = false,
    val message: UserMessage? = null,
    val navRequest: NavRequest<SettingsDestination>? = null,
    /** The signed in account is the creator, so the hub offers the moderation panel. */
    val isCreator: Boolean = false,
)

/** What the reader can do in Settings. */
public sealed interface SettingsEvent {
    /** Chooses what to do with titles of [rating]. */
    public data class SetRatingAction(
        val rating: ContentRating,
        val action: ContentAction,
    ) : SettingsEvent

    /** Offers or hides the repository listings of restricted sources. */
    public data class SetShowAdultSources(
        val enabled: Boolean,
    ) : SettingsEvent

    /** Turns the update check at launch on or off. */
    public data class SetAutoUpdateOnLaunch(
        val enabled: Boolean,
    ) : SettingsEvent

    /** Forgets every saved login and clears the web view's data. The view confirms first. */
    public data object ClearSavedLogins : SettingsEvent

    /** The reader tapped a row of the hub that opens a page. */
    public data class OpenRow(
        val row: SettingsRow,
    ) : SettingsEvent

    /** The view showed the message with this id once. */
    public data class MessageShown(
        val id: Long,
    ) : SettingsEvent

    /** The view performed the request with this id. */
    public data class NavHandled(
        val id: Long,
    ) : SettingsEvent
}
