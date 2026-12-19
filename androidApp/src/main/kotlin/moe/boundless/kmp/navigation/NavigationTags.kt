package moe.boundless.kmp.navigation

import moe.boundless.core.model.navigation.AppTab

/**
 * Test tags of the shell. The tab tags the benchmarks tap are in `ui/TestTags.kt` (`tab_library` to `tab_settings`) and reach the bar
 * and the sidebar through [testTag]; these are the rest.
 */
internal object NavigationTags {
    /** The area that holds the current screen, beside the bar or the sidebar. */
    const val HOST = "nav_host"

    /** The Continue Reading button over the Library. */
    const val CONTINUE_BUTTON = "nav_continue_button"

    /** The pin button of the slid over sidebar, which docks it for good. */
    const val SIDEBAR_PIN = "nav_sidebar_pin"

    /** The collapse button of the docked sidebar. */
    const val SIDEBAR_COLLAPSE = "nav_sidebar_collapse"

    /** The list of tabs in the slid over sidebar. */
    const val SIDEBAR_DRAWER = "nav_sidebar_drawer"

    /** The grabber that hints at the leading edge. */
    const val SIDEBAR_HINT = "nav_sidebar_hint"

    /** The snackbars of the shell: the exit question and the collapsed sidebar. */
    const val NOTICES = "nav_notices"

    /** The tag of a tab's row in the slid over sidebar. */
    fun drawerRow(tab: AppTab): String = "nav_drawer_${tab.storedName}"
}
