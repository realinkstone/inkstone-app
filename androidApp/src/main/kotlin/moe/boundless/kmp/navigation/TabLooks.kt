package moe.boundless.kmp.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.graphics.vector.ImageVector
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.TestTags

/** The word under the tab's icon. More is called More on a phone; the Flutter sidebar of a Mac calls it Settings. */
@StringRes
internal fun AppTab.labelRes(): Int =
    when (this) {
        AppTab.Library -> R.string.nav_library
        AppTab.Browse -> R.string.nav_browse
        AppTab.Search -> R.string.nav_search
        AppTab.History -> R.string.nav_history
        AppTab.More -> R.string.nav_more
        AppTab.Updates -> R.string.nav_updates
        AppTab.Upcoming -> R.string.nav_upcoming
        AppTab.Stats -> R.string.nav_stats
        AppTab.Community -> R.string.nav_community
    }

/** The tab's icon: filled while the tab is shown, outlined otherwise, as Material 3 draws a navigation item. */
internal fun AppTab.icon(selected: Boolean): ImageVector =
    when (this) {
        AppTab.Library -> if (selected) LibraryGlyphFilled else LibraryGlyphOutline
        AppTab.Browse -> if (selected) Icons.Filled.Explore else Icons.Outlined.Explore
        AppTab.Search -> if (selected) Icons.Filled.Search else Icons.Outlined.Search
        AppTab.History -> if (selected) Icons.Filled.History else Icons.Outlined.History
        AppTab.More -> if (selected) Icons.Filled.MoreHoriz else Icons.Outlined.MoreHoriz
        AppTab.Updates -> if (selected) Icons.Filled.NewReleases else Icons.Outlined.NewReleases
        AppTab.Upcoming -> if (selected) Icons.Filled.Event else Icons.Outlined.Event
        AppTab.Stats -> if (selected) Icons.Filled.Insights else Icons.Outlined.Insights
        AppTab.Community -> if (selected) Icons.Filled.Groups else Icons.Outlined.Groups
    }

/** The test tag of the tab's item in the bar and the sidebar. The benchmarks find a tab by it, More as `tab_settings`. */
internal val AppTab.testTag: String
    get() =
        when (this) {
            AppTab.Library -> TestTags.TAB_LIBRARY
            AppTab.Browse -> TestTags.TAB_BROWSE
            AppTab.Search -> TestTags.TAB_SEARCH
            AppTab.History -> TestTags.TAB_HISTORY
            AppTab.More -> TestTags.TAB_SETTINGS
            AppTab.Updates -> TestTags.TAB_UPDATES
            AppTab.Upcoming -> TestTags.TAB_UPCOMING
            AppTab.Stats -> TestTags.TAB_STATS
            AppTab.Community -> TestTags.TAB_COMMUNITY
        }
