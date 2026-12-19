package moe.boundless.kmp.navsettings

import moe.boundless.core.model.navigation.SidebarLayout
import kotlin.math.min

/** Whether the sidebar choice is drawn: only in a window of a tablet's size, whose shortest side is at least 600 dp. */
internal fun showsSidebarChoice(
    widthDp: Float,
    heightDp: Float,
): Boolean = min(widthDp, heightDp) >= SidebarLayout.TABLET_SHORTEST_SIDE
