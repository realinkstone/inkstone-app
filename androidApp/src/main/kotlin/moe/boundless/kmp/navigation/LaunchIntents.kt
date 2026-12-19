package moe.boundless.kmp.navigation

import android.content.Intent
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.feature.shell.AppLinkRequests
import moe.boundless.feature.shell.TabSwitchRequests

/** What an intent asks the shell for: a link to open, a tab to show, or both. Never empty. */
internal class IntentOffer(
    val link: String?,
    val tab: AppTab?,
)

/**
 * Reads the intent the activity was started or woken with (design 12.7 and 12.8). The data string of a `boundless://` or
 * `https://boundless.moe` link, and the `moe.boundless.kmp.TAB` extra of a home screen shortcut, go to the two mailboxes of
 * `feature/shell`, which hold them until the shell holder is there to take them, so a cold start from a link and a warm link work
 * the same way. An activity that is created again after a rotation or after the process died must not replay the intent it was first
 * started with, or the reader would be sent to the same page on every recreation.
 */
internal object LaunchIntents {
    /** The extra a home screen shortcut carries: the stored name of the tab to show. */
    const val EXTRA_TAB: String = "moe.boundless.kmp.TAB"

    /**
     * True when the intent in hand was already acted on: the activity comes back from saved state, or the reader relaunched it from
     * Recents, where Android hands the original link intent over again with the launched from history flag.
     */
    fun isReplay(
        hasSavedState: Boolean,
        flags: Int,
    ): Boolean = hasSavedState || (flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0

    /**
     * The offer an intent makes, or null when it makes none: [recreated] is true when the activity is being created again from
     * saved state, a link or a tab name that is blank offers nothing, and a tab name this build does not know offers no tab.
     */
    fun read(
        dataString: String?,
        tabName: String?,
        recreated: Boolean,
    ): IntentOffer? {
        if (recreated) return null
        val link = dataString?.takeIf { it.isNotBlank() }
        val tab = AppTab.ofStoredName(tabName)
        return if (link == null && tab == null) null else IntentOffer(link, tab)
    }

    /** Hands an offer to the mailboxes. The shell shows Library for a tab the reader hid, so a request always lands somewhere. */
    fun deliver(
        offer: IntentOffer?,
        links: AppLinkRequests,
        tabs: TabSwitchRequests,
    ) {
        if (offer == null) return
        offer.link?.let(links::offer)
        offer.tab?.let(tabs::request)
    }
}
