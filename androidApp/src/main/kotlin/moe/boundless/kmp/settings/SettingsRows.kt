package moe.boundless.kmp.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FamilyRestroom
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.feature.settings.ContentSection
import moe.boundless.feature.settings.SettingsEvent
import moe.boundless.feature.settings.SettingsRow
import moe.boundless.feature.settings.SourcesSection
import moe.boundless.kmp.R

/** Why a rating's control cannot be changed: a floor holds whatever is chosen (design section 7). */
internal enum class RatingLock {
    /** Mature titles stay hidden until the reader signs in. */
    SignIn,

    /** Restricted titles stay hidden until restricted content is unlocked. */
    Locked,
}

/** One rating's line in the Content card: what was saved and whether it can be changed. */
internal data class RatingRow(
    val rating: ContentRating,
    val selected: ContentAction,
    val lock: RatingLock?,
) {
    val enabled: Boolean get() = lock == null
}

/** The three rating lines, in the order the card shows them. The choices are shown as saved, a locked one disabled beside its reason. */
internal fun ratingRows(content: ContentSection): List<RatingRow> =
    listOf(
        RatingRow(ContentRating.Unknown, content.unknownAction, lock = null),
        RatingRow(ContentRating.Mature, content.matureAction, lock = if (content.matureLocked) RatingLock.SignIn else null),
        RatingRow(ContentRating.Restricted, content.restrictedAction, lock = if (content.restrictedLocked) RatingLock.Locked else null),
    )

/** The segments of every rating's control, in the order they read. */
internal val ActionChoices: List<ContentAction> = listOf(ContentAction.Show, ContentAction.Blur, ContentAction.Hide)

/** What choosing [tapped] sends: nothing for a locked line, which the control already disables, and nothing for the choice already saved. */
internal fun RatingRow.eventFor(tapped: ContentAction): SettingsEvent? =
    if (!enabled ||
        tapped == selected
    ) {
        null
    } else {
        SettingsEvent.SetRatingAction(rating, tapped)
    }

/** The line for the adult sources switch: the saved choice, and whether it can be changed now. */
internal data class AdultSourcesRow(
    val checked: Boolean,
    val enabled: Boolean,
)

/** The adult sources switch. It is enabled only once restricted content is unlocked, and shows the saved choice either way. */
internal fun adultSourcesRow(content: ContentSection): AdultSourcesRow =
    AdultSourcesRow(checked = content.showAdultSources, enabled = content.canShowAdultSources)

/** What flipping the adult sources switch to [checked] sends: nothing while it is disabled or when nothing changes. */
internal fun AdultSourcesRow.eventFor(checked: Boolean): SettingsEvent? =
    if (!enabled ||
        checked == this.checked
    ) {
        null
    } else {
        SettingsEvent.SetShowAdultSources(checked)
    }

/** What flipping the launch update switch to [checked] sends: nothing when it already says so. */
internal fun autoUpdateEvent(
    sources: SourcesSection,
    checked: Boolean,
): SettingsEvent? = if (checked == sources.autoUpdateOnLaunch) null else SettingsEvent.SetAutoUpdateOnLaunch(checked)

/** Whether the clear button can be pressed: not while a clear is already running. */
internal fun clearLoginsEnabled(sources: SourcesSection): Boolean = !sources.isClearingLogins

/** The word above a rating's control. */
@StringRes
internal fun ContentRating.labelRes(): Int =
    when (this) {
        ContentRating.Unknown -> R.string.settings_rating_unknown
        ContentRating.Mature -> R.string.settings_rating_mature
        ContentRating.Restricted -> R.string.settings_rating_restricted
    }

/** The word of a segment. */
@StringRes
internal fun ContentAction.labelRes(): Int =
    when (this) {
        ContentAction.Show -> R.string.settings_action_show
        ContentAction.Blur -> R.string.settings_action_blur
        ContentAction.Hide -> R.string.settings_action_hide
    }

/** The reason a locked control gives. */
@StringRes
internal fun RatingLock.reasonRes(): Int =
    when (this) {
        RatingLock.SignIn -> R.string.settings_mature_locked
        RatingLock.Locked -> R.string.settings_restricted_locked
    }

/** The badge colors of the hub rows (design section 5). Navigation takes the accent tint, so it leaves its color out. */
internal object HubColors {
    /** Appearance, and Reading Settings. */
    val Violet: Color = Color(0xFF4B3AED)

    /** Library Updates. */
    val Red: Color = Color(0xFFD62828)

    /** Content. */
    val Cyan: Color = Color(0xFF17AACB)

    /** Sources, and Statistics. */
    val Green: Color = Color(0xFF12A37E)

    /** Recent Updates. */
    val Amber: Color = Color(0xFFF59E0B)

    /** Backup and Restore. */
    val Blue: Color = Color(0xFF4B7BEC)

    /** Parental Controls. */
    val Orange: Color = Color(0xFFE8732A)
}

/**
 * One row of the More hub that opens a page of its own: what it looks like and which holder row it sends. A row with no
 * [iconColor] takes the accent tint.
 */
@Immutable
internal data class HubRow(
    val row: SettingsRow,
    val icon: ImageVector,
    @StringRes val labelRes: Int,
    @StringRes val summaryRes: Int,
    val tag: String,
    val iconColor: Color = Color.Unspecified,
)

/** A titled group of hub rows. [key] is the stable key of the group's item in the list. */
@Immutable
internal data class HubGroup(
    val key: String,
    @StringRes val titleRes: Int,
    val rows: List<HubRow>,
)

/** The Appearance group of the hub: the page for accent, display, theme and font. */
internal val AppearanceGroup: HubGroup =
    HubGroup(
        key = "hub_appearance",
        titleRes = R.string.settings_group_appearance,
        rows =
            listOf(
                HubRow(
                    row = SettingsRow.Appearance,
                    icon = Icons.Outlined.Palette,
                    labelRes = R.string.settings_row_appearance,
                    summaryRes = R.string.settings_row_appearance_summary,
                    tag = SettingsTags.MORE_APPEARANCE,
                    iconColor = HubColors.Violet,
                ),
            ),
    )

/** The Library group of the hub: the Navigation and Library Updates pages, in the order of the iOS hub. */
internal val LibraryGroup: HubGroup =
    HubGroup(
        key = "hub_library",
        titleRes = R.string.settings_group_library,
        rows =
            listOf(
                HubRow(
                    row = SettingsRow.Navigation,
                    icon = Icons.Outlined.ViewCarousel,
                    labelRes = R.string.settings_row_navigation,
                    summaryRes = R.string.settings_row_navigation_summary,
                    tag = SettingsTags.MORE_NAVIGATION,
                ),
                HubRow(
                    row = SettingsRow.LibraryUpdates,
                    icon = Icons.Outlined.Notifications,
                    labelRes = R.string.settings_row_library_updates,
                    summaryRes = R.string.settings_row_library_updates_summary,
                    tag = SettingsTags.MORE_LIBRARY_UPDATES,
                    iconColor = HubColors.Red,
                ),
                HubRow(
                    row = SettingsRow.RecentUpdates,
                    icon = Icons.Outlined.NewReleases,
                    labelRes = R.string.settings_row_recent_updates,
                    summaryRes = R.string.settings_row_recent_updates_summary,
                    tag = SettingsTags.MORE_RECENT_UPDATES,
                    iconColor = HubColors.Amber,
                ),
                HubRow(
                    row = SettingsRow.Upcoming,
                    icon = Icons.Outlined.Event,
                    labelRes = R.string.settings_row_upcoming,
                    summaryRes = R.string.settings_row_upcoming_summary,
                    tag = SettingsTags.MORE_UPCOMING,
                    iconColor = HubColors.Cyan,
                ),
                HubRow(
                    row = SettingsRow.Statistics,
                    icon = Icons.Outlined.QueryStats,
                    labelRes = R.string.settings_row_statistics,
                    summaryRes = R.string.settings_row_statistics_summary,
                    tag = SettingsTags.MORE_STATISTICS,
                    iconColor = HubColors.Green,
                ),
                HubRow(
                    row = SettingsRow.Downloads,
                    icon = Icons.Outlined.Download,
                    labelRes = R.string.settings_row_downloads,
                    summaryRes = R.string.settings_row_downloads_summary,
                    tag = SettingsTags.MORE_DOWNLOADS,
                    iconColor = HubColors.Cyan,
                ),
                HubRow(
                    row = SettingsRow.LocalFiles,
                    icon = Icons.Outlined.FolderOpen,
                    labelRes = R.string.settings_row_local_files,
                    summaryRes = R.string.settings_row_local_files_summary,
                    tag = SettingsTags.MORE_LOCAL_FILES,
                    iconColor = HubColors.Cyan,
                ),
                HubRow(
                    row = SettingsRow.Servers,
                    icon = Icons.Outlined.Dns,
                    labelRes = R.string.settings_row_servers,
                    summaryRes = R.string.settings_row_servers_summary,
                    tag = SettingsTags.MORE_SERVERS,
                    iconColor = HubColors.Cyan,
                ),
                HubRow(
                    row = SettingsRow.Tracking,
                    icon = Icons.Outlined.Sync,
                    labelRes = R.string.settings_row_tracking,
                    summaryRes = R.string.settings_row_tracking_summary,
                    tag = SettingsTags.MORE_TRACKING,
                    iconColor = HubColors.Green,
                ),
                HubRow(
                    row = SettingsRow.Backup,
                    icon = Icons.Outlined.Backup,
                    labelRes = R.string.settings_row_backup,
                    summaryRes = R.string.settings_row_backup_summary,
                    tag = SettingsTags.MORE_BACKUP,
                    iconColor = HubColors.Blue,
                ),
            ),
    )

/** The Extensions group of the hub: the Sources page, then Source Preferences (drawn by [ExtensionsHubGroup]). */
internal val SourcesGroup: HubGroup =
    HubGroup(
        key = "hub_sources",
        titleRes = R.string.settings_group_extensions,
        rows =
            listOf(
                HubRow(
                    row = SettingsRow.Sources,
                    icon = Icons.Outlined.Extension,
                    labelRes = R.string.settings_row_sources,
                    summaryRes = R.string.settings_row_sources_summary,
                    tag = SettingsTags.MORE_SOURCES,
                    iconColor = HubColors.Green,
                ),
            ),
    )

/** The Network group of the hub: the page with the connection test and Sync Only on Wi-Fi. */
internal val NetworkGroup: HubGroup =
    HubGroup(
        key = "hub_network",
        titleRes = R.string.settings_group_network,
        rows =
            listOf(
                HubRow(
                    row = SettingsRow.Network,
                    icon = Icons.Outlined.Language,
                    labelRes = R.string.settings_row_network,
                    summaryRes = R.string.settings_row_network_summary,
                    tag = SettingsTags.MORE_NETWORK,
                    iconColor = HubColors.Blue,
                ),
            ),
    )

/** The row of Content & Family that is a page of the holder: Parental Controls. The Content row beside it is drawn by the hub itself. */
internal val FamilyGroup: HubGroup =
    HubGroup(
        key = "hub_family",
        titleRes = R.string.settings_group_content_family,
        rows =
            listOf(
                HubRow(
                    row = SettingsRow.ParentalControls,
                    icon = Icons.Outlined.FamilyRestroom,
                    labelRes = R.string.settings_row_parental,
                    summaryRes = R.string.settings_row_parental_summary,
                    tag = SettingsTags.MORE_PARENTAL,
                    iconColor = HubColors.Orange,
                ),
            ),
    )

/** The row of Support that is a page of the holder: the Error Log. Contact and Community, drawn by [SupportHubGroup], open outside the app. */
internal val SupportGroup: HubGroup =
    HubGroup(
        key = "hub_support",
        titleRes = R.string.settings_group_support,
        rows =
            listOf(
                HubRow(
                    row = SettingsRow.ErrorLog,
                    icon = Icons.Outlined.BugReport,
                    labelRes = R.string.settings_row_error_log,
                    summaryRes = R.string.settings_row_error_log_summary,
                    tag = SettingsTags.MORE_ERROR_LOG,
                    iconColor = HubColors.Red,
                ),
            ),
    )

/** The Notifications group of the hub: the page for push notifications and the two reading reminders. */
internal val NotificationsGroup: HubGroup =
    HubGroup(
        key = "hub_notifications",
        titleRes = R.string.settings_group_notifications,
        rows =
            listOf(
                HubRow(
                    row = SettingsRow.Notifications,
                    icon = Icons.Outlined.NotificationsActive,
                    labelRes = R.string.settings_row_notifications,
                    summaryRes = R.string.settings_row_notifications_summary,
                    tag = SettingsTags.MORE_NOTIFICATIONS,
                    iconColor = HubColors.Red,
                ),
            ),
    )

/** The Privacy group of the hub: the lock that keeps anyone from opening the app, what is hidden, and what the system lets the app do. */
internal val PrivacyGroup: HubGroup =
    HubGroup(
        key = "hub_privacy",
        titleRes = R.string.settings_group_privacy,
        rows =
            listOf(
                HubRow(
                    row = SettingsRow.AppLock,
                    icon = Icons.Outlined.Lock,
                    labelRes = R.string.settings_row_app_lock,
                    summaryRes = R.string.settings_row_app_lock_summary,
                    tag = SettingsTags.MORE_APP_LOCK,
                    iconColor = HubColors.Violet,
                ),
                HubRow(
                    row = SettingsRow.SourceSafety,
                    icon = Icons.Outlined.VisibilityOff,
                    labelRes = R.string.settings_row_source_safety,
                    summaryRes = R.string.settings_row_source_safety_summary,
                    tag = SettingsTags.MORE_SOURCE_SAFETY,
                    iconColor = HubColors.Cyan,
                ),
                HubRow(
                    row = SettingsRow.Permissions,
                    icon = Icons.Outlined.AdminPanelSettings,
                    labelRes = R.string.settings_row_permissions,
                    summaryRes = R.string.settings_row_permissions_summary,
                    tag = SettingsTags.MORE_PERMISSIONS,
                    iconColor = HubColors.Green,
                ),
            ),
    )

/** The Sync group of the hub: the Account Sync page, which pushes and pulls the library. The profile is its own card at the top. */
internal val AccountGroup: HubGroup =
    HubGroup(
        key = "hub_account",
        titleRes = R.string.settings_group_account,
        rows =
            listOf(
                HubRow(
                    row = SettingsRow.AccountSync,
                    icon = Icons.Outlined.Person,
                    labelRes = R.string.settings_row_account_sync,
                    summaryRes = R.string.settings_row_account_sync_summary,
                    tag = SettingsTags.MORE_ACCOUNT_SYNC,
                    iconColor = HubColors.Violet,
                ),
            ),
    )

/**
 * The groups of rows the hub shows that open a page of the holder, in the order they come down the page. The Reading group and
 * the Content and Source settings cards sit between them (see [SettingsScreen]). Every [SettingsRow] of the holder has exactly
 * one row here.
 */
internal val HubGroups: List<HubGroup> =
    listOf(
        AccountGroup,
        AppearanceGroup,
        LibraryGroup,
        PrivacyGroup,
        NotificationsGroup,
        SourcesGroup,
        NetworkGroup,
        FamilyGroup,
        SupportGroup,
    )

/** The keys and content types of the hub list's items. The group keys come from [HubGroups], so these cannot meet them. */
internal object HubContentTypes {
    /** A group of rows that open pages. */
    const val GROUP = "group"

    /** A card of controls. */
    const val CARD = "card"

    /** The key of the Reading group's item. */
    const val READING_KEY = "hub_reading"

    /** The key of the Content card's item. */
    const val CONTENT_KEY = "hub_content"

    /** The key of the profile card at the top of the hub. */
    const val PROFILE_KEY = "hub_profile"

    /** The key of the Source settings card's item. */
    const val SOURCE_SETTINGS_KEY = "hub_source_settings"
}
