package moe.boundless.kmp.navigation

import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import moe.boundless.core.model.navigation.ShellChrome
import moe.boundless.core.model.navigation.SidebarMode

/**
 * The navigation chrome the suite scaffold draws for [chrome] (design 12.3): the bar wherever the rule shows one, the permanent
 * drawer where the sidebar is docked. The rule has already decided from the window, so this never looks at a width. The Material
 * rail is used only for the cinematic style, which folds a docked sidebar to a slim rail of icons; a tablet window that cannot dock
 * the sidebar keeps the bar and slides the sidebar over it.
 */
internal fun suiteTypeFor(
    chrome: ShellChrome,
    cinematic: Boolean = false,
): NavigationSuiteType =
    when {
        chrome.showsTabBar -> NavigationSuiteType.NavigationBar
        chrome.sidebar == SidebarMode.Docked -> if (cinematic) NavigationSuiteType.NavigationRail else NavigationSuiteType.NavigationDrawer
        else -> NavigationSuiteType.None
    }
