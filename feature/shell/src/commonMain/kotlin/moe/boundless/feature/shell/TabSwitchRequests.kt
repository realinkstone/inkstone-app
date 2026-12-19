package moe.boundless.feature.shell

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate
import moe.boundless.core.model.navigation.AppTab

/**
 * A one shot request to switch the tab in front from outside the screens: the home screen shortcuts, which fire from platform
 * code with no view of their own (the Flutter `TabSwitchRequests`). The shell collects [pending] and takes the request with
 * [consume], so one tap is never replayed on a later redraw, and a request made before the shell exists (the app launched
 * straight from a shortcut) is still there when it starts.
 *
 * One instance for the app: the platform entry point and the shell holder get it from the graph.
 */
public class TabSwitchRequests {
    private val waiting = MutableStateFlow<AppTab?>(null)

    /** The request not yet taken, or null. */
    public val pending: StateFlow<AppTab?> get() = waiting

    /**
     * Asks for [tab]. The shell shows Library instead when the reader hid [tab], so a request always lands somewhere. A newer
     * request replaces an older one not yet taken.
     */
    public fun request(tab: AppTab) {
        waiting.value = tab
    }

    /** Takes the request and clears it in one step. Null when there is none. */
    public fun consume(): AppTab? = waiting.getAndUpdate { null }
}
