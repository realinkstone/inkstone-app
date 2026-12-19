package moe.boundless.kmp.shortcuts

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.kmp.R
import moe.boundless.kmp.navigation.LaunchIntents

/** One home screen shortcut: a stable id, the label and icon it shows, and the stored name of the tab a tap shows. */
internal data class ShortcutSpec(
    val id: String,
    @StringRes val labelRes: Int,
    @DrawableRes val iconRes: Int,
    val tabExtra: String,
)

/**
 * The home screen shortcuts as plain data (design 12.8). They are the tabs `ShellTabs.shortcutTabs` offers, in the reader's order
 * with hidden tabs left out, so Library, Browse, Search and History by default. More is never offered, whatever list it is given.
 * A tap becomes the tab request of the mailbox in `MainActivity`, through the [LaunchIntents.EXTRA_TAB] extra.
 */
internal object ShortcutSpecs {
    /** The extra a shortcut's intent carries, the stored name of its tab. */
    const val EXTRA_TAB: String = LaunchIntents.EXTRA_TAB

    /** The shortcuts for [tabs], in their order. */
    fun of(tabs: List<AppTab>): List<ShortcutSpec> = tabs.mapNotNull(::specFor)

    private fun specFor(tab: AppTab): ShortcutSpec? {
        val look =
            when (tab) {
                AppTab.Library -> R.string.nav_library to R.drawable.ic_shortcut_library
                AppTab.Browse -> R.string.nav_browse to R.drawable.ic_shortcut_browse
                AppTab.Search -> R.string.nav_search to R.drawable.ic_shortcut_search
                AppTab.History -> R.string.nav_history to R.drawable.ic_shortcut_history
                AppTab.More, AppTab.Updates, AppTab.Upcoming, AppTab.Stats, AppTab.Community -> return null
            }
        return ShortcutSpec(id = idOf(tab), labelRes = look.first, iconRes = look.second, tabExtra = tab.storedName)
    }

    /** The id of the shortcut for [tab]. It does not change between releases, so a republish replaces the old one. */
    fun idOf(tab: AppTab): String = "tab_${tab.storedName}"
}
