package moe.boundless.desktop.ui.more

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.MoreRoute
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.SettingsDestination
import moe.boundless.feature.settings.search.SearchResultRow
import moe.boundless.feature.settings.search.SettingsPlatform
import moe.boundless.feature.settings.search.SettingsSearch
import moe.boundless.feature.settings.search.SettingsSearchEvent
import moe.boundless.feature.settings.search.SettingsSearchViewModel
import moe.boundless.ui.mint.MintToggleRow
import org.koin.core.parameter.parametersOf
import moe.boundless.ui.app.settings.search.SettingsSearchScreen as MintSettingsSearchScreen

/** Which results this app leaves out: settings of the phone app, or of a control this window does not have. */
internal object SettingsSearchRules {
    /** Pairs of the section a result lives in and its label. */
    private val NOT_ON_DESKTOP: Set<Pair<String, String>> =
        setOf(
            "Appearance" to "App Icon",
            "Appearance" to "Frame rate",
            "Navigation" to "Tab Bar",
            "Navigation" to "Hide Tab Bar While Scrolling",
            "Navigation" to "Continue Reading Button",
            "Navigation" to "Sidebar",
            "Appearance" to "Interface Text Size",
            "Appearance" to "Interface Font",
            "Appearance" to "Launch Animation",
            "Appearance" to "Loading Indicator Weight",
            "Appearance" to "Loading Indicator Style",
            "Appearance" to "Wallpaper",
            "Library Updates" to "Notify on new chapters",
            "Library Updates" to "One notification per title",
            "Library Updates" to "Wi-Fi only",
            "Library Updates" to "Unmetered only",
            "Library Updates" to "Hide notification content",
            "Downloads" to "Download Over Cellular",
            "Downloads" to "Wi-Fi Only for Auto-Downloads",
            "Download Queue" to "Download on Mobile Data This Session",
            "Network" to "Sync Only on Wi-Fi",
            "Notifications" to "Push Notifications",
            "Notifications" to "Don't Lose Your Streak",
            "Notifications" to "Remind Me If Behind",
            "Notifications" to "Chapters Per Week",
            "Source Safety" to "Update Notifications",
            "Reading Settings" to "Show Battery",
            "Reading Settings" to "Progress Bar Label",
            "Reading Settings" to "Double Tap Animation Speed",
            "Reading Settings" to "Haptic Feedback",
            "Reading Settings" to "Tap to Pause Instead of Hold",
            "Reading Settings" to "Show Actions on Long Tap",
            "Reading" to "Live Translation",
        )

    private val PAGES_MISSING = setOf("Permissions", "Live Translation")

    /** The index has an Android and an Apple reading. A desktop window is nearer the Mac: no volume keys, no notch. */
    val PLATFORM: SettingsPlatform = SettingsPlatform.Apple

    /** Whether this app has the setting [row] names. */
    fun offered(row: SearchResultRow): Boolean = row.section !in PAGES_MISSING && (row.section to row.label.text) !in NOT_ON_DESKTOP

    // The words that find the Discord switch besides its own: it lives on the hub, not on a page the shared index could name.
    private val DISCORD_WORDS =
        listOf(MoreText.GROUP_DISCORD, MoreText.DISCORD_ACTIVITY, MoreText.DISCORD_ACTIVITY_NOTE, "rich presence status profile")
            .joinToString(" ")
            .lowercase()

    /** Whether [query] finds the Show Reading Activity switch: every word of it is somewhere in the group, the row or its note. */
    fun findsReadingActivity(query: String): Boolean {
        val words = SettingsSearch.words(query)
        return words.isNotEmpty() && words.all { it in DISCORD_WORDS }
    }

    /** [results] as this app shows them. */
    fun shown(results: List<SearchResultRow>): List<SearchResultRow> = results.filter(::offered)
}

/** The Search Settings page: the shared Mint screen, reached from Ctrl+K and from More. A tapped result pushes the page it names. */
@Composable
internal fun SettingsSearchScreen() {
    val holder =
        rememberHolder<SettingsSearchViewModel>(key = "settings-search-page", parameters = { parametersOf(SettingsSearchRules.PLATFORM) })
    val state by holder.state.collectAsState()
    val navigator = LocalNavigator.current
    val shown = remember(state) { state.copy(results = SettingsSearchRules.shown(state.results)) }
    val send = remember(holder) { { event: SettingsSearchEvent -> holder.onEvent(event) } }
    val activity = rememberReadingActivity()
    SettingsMintPage { padding, animate, onBack ->
        MintSettingsSearchScreen(
            shown,
            send,
            onBack,
            { navigator.push(it.toRoute()) },
            contentPadding = padding,
            animate = animate,
        ) { query ->
            // The Discord switch is a result of its own where Discord is on offer, and it flips in place.
            if (activity != null && SettingsSearchRules.findsReadingActivity(query)) {
                MintToggleRow(MoreText.DISCORD_ACTIVITY, activity.on, activity.onChange, note = MoreText.DISCORD_ACTIVITY_NOTE)
            }
        }
    }
}

/** The page a result of the settings search opens. */
internal fun SettingsDestination.toRoute(): Route =
    when (this) {
        SettingsDestination.Sources -> Route.Sources()

        SettingsDestination.Navigation -> Route.NavigationSettings

        SettingsDestination.LibraryUpdates -> Route.LibraryUpdates

        SettingsDestination.Appearance -> MoreRoute.Appearance

        SettingsDestination.AccountSync -> Route.AccountSync

        SettingsDestination.RecentUpdates -> Route.Updates

        SettingsDestination.Upcoming -> Route.Upcoming

        SettingsDestination.UpcomingSettings -> Route.UpcomingSettings

        SettingsDestination.Statistics -> Route.Stats

        SettingsDestination.Backup -> Route.Backup

        SettingsDestination.LocalFiles -> Route.LocalFiles

        SettingsDestination.Servers -> Route.Servers

        SettingsDestination.Storage -> Route.Storage

        SettingsDestination.Downloads -> Route.Downloads

        SettingsDestination.DownloadQueue -> Route.DownloadQueue

        SettingsDestination.Tracking -> Route.Tracking

        SettingsDestination.AppLock -> Route.AppLock

        SettingsDestination.ParentalControls -> Route.ParentalControls

        SettingsDestination.SourceSafety -> Route.SourceSafety

        SettingsDestination.Notifications -> Route.Notifications

        // There is no Permissions page here (the system settings are the system's own), and the search leaves its rows out.
        SettingsDestination.Permissions -> Route.Notifications

        SettingsDestination.LibraryCards -> Route.LibraryCards

        SettingsDestination.CardBadges -> Route.CardBadges

        SettingsDestination.Network -> Route.Network

        SettingsDestination.SeriesPage -> Route.SeriesPage

        // Pages this app does not have; the search never lists them.
        SettingsDestination.Translation, SettingsDestination.Background, SettingsDestination.CoverPanorama -> MoreRoute.Appearance

        SettingsDestination.ErrorLog -> Route.ErrorLog

        SettingsDestination.Content -> Route.ContentSettings

        SettingsDestination.TextReplace -> Route.TextReplacement

        SettingsDestination.SourcePreferences -> Route.SourcePreferences

        is SettingsDestination.ReadingSettings -> Route.ReadingSettings(tab.name)
    }
