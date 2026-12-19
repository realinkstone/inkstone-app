package moe.boundless.kmp.navigation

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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import moe.boundless.core.model.navigation.AppTab

// Pieces of the Android navigation layer that the shared surface kit names. The desktop has no cover flight and reads no system
// animation setting yet.

/** Whether the reader asked for no motion: Reduce visual effects, or Windows with its animation effects off. */
@Composable
internal fun rememberReduceMotion(): Boolean = moe.boundless.desktop.ui.shell.LocalReduceMotion.current

/** Marks a cover as a place the series page can grow from. The desktop has no cover flight, so nothing is marked. */
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun Modifier.coverFlightSource(key: String?): Modifier = this

/** The tab's icon: filled while the tab is shown, outlined otherwise, as the Android app draws it. */
internal fun AppTab.icon(selected: Boolean): ImageVector =
    when (this) {
        AppTab.Library -> if (selected) Icons.Filled.CollectionsBookmark else Icons.Outlined.CollectionsBookmark
        AppTab.Browse -> if (selected) Icons.Filled.Explore else Icons.Outlined.Explore
        AppTab.Search -> if (selected) Icons.Filled.Search else Icons.Outlined.Search
        AppTab.History -> if (selected) Icons.Filled.History else Icons.Outlined.History
        AppTab.More -> if (selected) Icons.Filled.MoreHoriz else Icons.Outlined.MoreHoriz
        AppTab.Updates -> if (selected) Icons.Filled.NewReleases else Icons.Outlined.NewReleases
        AppTab.Upcoming -> if (selected) Icons.Filled.Event else Icons.Outlined.Event
        AppTab.Stats -> if (selected) Icons.Filled.Insights else Icons.Outlined.Insights
        AppTab.Community -> if (selected) Icons.Filled.Groups else Icons.Outlined.Groups
    }
