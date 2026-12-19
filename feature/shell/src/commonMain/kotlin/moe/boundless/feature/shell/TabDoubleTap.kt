package moe.boundless.feature.shell

import moe.boundless.core.model.navigation.AppTab

/**
 * Tells a double tap on a tab from two single ones. A tap is the second of a pair when it lands on the same tab within
 * [windowMillis] of the one before, and a pair ends there, so a third quick tap starts a new one. The first tap is never held back:
 * the tab switches at once and the pair is judged when the second tap arrives.
 */
internal class TabDoubleTap(
    private val windowMillis: Long = WINDOW_MILLIS,
) {
    private var lastTab: AppTab? = null
    private var lastAtMillis = 0L

    /** Counts a tap on [tab] at [nowMillis] and says whether it completed a double tap. */
    fun tapped(
        tab: AppTab,
        nowMillis: Long,
    ): Boolean {
        val second = tab == lastTab && nowMillis - lastAtMillis in 0L..windowMillis
        lastTab = if (second) null else tab
        lastAtMillis = nowMillis
        return second
    }

    internal companion object {
        /** A little over the system's double tap time (300 ms on Android, about 350 ms on iOS), so a slow pair still counts. */
        const val WINDOW_MILLIS = 350L
    }
}
