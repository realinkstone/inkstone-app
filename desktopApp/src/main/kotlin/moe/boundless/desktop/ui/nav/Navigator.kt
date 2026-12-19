package moe.boundless.desktop.ui.nav

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The pages pushed over the tabs, the newest last. The tabs themselves are not on it: an empty stack means a tab is showing. Pages
 * taken off by Back are kept to go forward again, as a browser does, until a new page is pushed or a tab is chosen.
 */
internal class Navigator {
    private val pages = mutableStateListOf<Route>()
    private val ahead = mutableStateListOf<Route>()

    /** The pages from the oldest to the newest. */
    val stack: List<Route> get() = pages

    /** The page in front, or null when a tab is. */
    val top: Route? get() = pages.lastOrNull()

    /** Whether Forward has a page to bring back. */
    val canForward: Boolean get() = ahead.isNotEmpty()

    /** Pushes [route] over what shows now. The same page twice in a row is one page. A new page ends the way forward. */
    fun push(route: Route) {
        if (pages.lastOrNull() != route) {
            pages.add(route)
            ahead.clear()
        }
    }

    /** Takes the page in front off and keeps it for Forward. False when there was none. */
    fun pop(): Boolean {
        val last = pages.lastOrNull() ?: return false
        pages.removeAt(pages.lastIndex)
        ahead.add(last)
        return true
    }

    /** Brings back the page that Back took off. False when there is none. */
    fun forward(): Boolean {
        val next = ahead.lastOrNull() ?: return false
        ahead.removeAt(ahead.lastIndex)
        pages.add(next)
        return true
    }

    /** Removes every pushed page, back to the tab in front. A tab chosen this way leaves nothing to go forward to. */
    fun clear() {
        pages.clear()
        ahead.clear()
    }
}

internal val LocalNavigator = staticCompositionLocalOf<Navigator> { error("The window provides no navigator.") }
