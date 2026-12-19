package moe.boundless.kmp.navigation

import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.settings.ReadingTab
import moe.boundless.feature.settings.SettingsDestination

/** Opens the page a settings destination names: what a row of the More hub and a result of the settings search both ask for. */
internal fun TabsActions.openSettings(destination: SettingsDestination) {
    when (destination) {
        SettingsDestination.Sources -> openSources()
        SettingsDestination.Navigation -> openNavigationSettings()
        SettingsDestination.LibraryUpdates -> openLibraryUpdates()
        SettingsDestination.Appearance -> openAppearance()
        SettingsDestination.AccountSync -> openAccountSync()
        SettingsDestination.RecentUpdates -> openUpdates()
        SettingsDestination.Upcoming -> openUpcoming()
        SettingsDestination.UpcomingSettings -> openUpcomingSettings()
        SettingsDestination.Statistics -> openStats()
        SettingsDestination.Backup -> openBackup()
        SettingsDestination.Downloads -> openDownloads()
        SettingsDestination.LocalFiles -> openLocalFiles()
        SettingsDestination.Servers -> openServers()
        SettingsDestination.Storage -> openStorage()
        SettingsDestination.Notifications -> openNotifications()
        SettingsDestination.Permissions -> openPermissions()
        SettingsDestination.LibraryCards -> openLibraryCards()
        SettingsDestination.CardBadges -> openCardBadges()
        SettingsDestination.SeriesPage -> openSeriesPage()
        SettingsDestination.Network -> openNetwork()
        SettingsDestination.Translation -> openTranslation()
        SettingsDestination.TextReplace -> openTextReplace()
        SettingsDestination.Background -> openBackground()
        SettingsDestination.CoverPanorama -> openCoverPanorama()
        SettingsDestination.DownloadQueue -> openDownloadQueue()
        SettingsDestination.Tracking -> openTracking()
        SettingsDestination.AppLock -> openAppLock()
        SettingsDestination.ParentalControls -> openParentalControls()
        SettingsDestination.SourceSafety -> openSourceSafety()
        SettingsDestination.ErrorLog -> openErrorLog()
        SettingsDestination.Content -> openContentSettings()
        SettingsDestination.SourcePreferences -> openSourcePreferences()
        is SettingsDestination.ReadingSettings -> openReadingSettings(destination.tab.toKind())
    }
}

internal fun ReadingTab.toKind(): ReadingSettingsKind =
    when (this) {
        ReadingTab.General -> ReadingSettingsKind.General
        ReadingTab.Comics -> ReadingSettingsKind.Comics
        ReadingTab.Novels -> ReadingSettingsKind.Novels
    }
