package moe.boundless.kmp.navigation

/**
 * A back stack that is a list of routes, starting with the tab scaffold, with the sidebar beside it. It follows [ShellNavigator]
 * and [SidebarHandle] the way the real ones do: the page already on top is not pushed twice, a pop to the tabs removes every pushed
 * page and leaves the scaffold, and every call is logged in order with the tab selections the test adds.
 */
internal class FakeBackStack :
    ShellNavigator,
    SidebarHandle {
    val routes = mutableListOf<Any>(TabsDest)
    val log = mutableListOf<String>()
    var snappedClosed = 0
        private set
    var closed = 0
        private set

    override fun open(route: Any) {
        if (routes.last() == route) return
        routes += route
        log += "open"
    }

    override fun popToTabs() {
        while (routes.size > 1) routes.removeAt(routes.lastIndex)
        log += "popToTabs"
    }

    override fun back() {
        if (routes.size > 1) routes.removeAt(routes.lastIndex)
        log += "back"
    }

    override fun replaceFront(route: Any) {
        // The tab scaffold is never replaced.
        if (routes.size <= 1) return
        routes.removeAt(routes.lastIndex)
        if (routes.last() != route) routes += route
        log += "replaceFront"
    }

    override fun snapClosed() {
        snappedClosed += 1
        log += "snapClosed"
    }

    override fun close() {
        closed += 1
        log += "close"
    }

    /** The routes on the stack, from the tabs up. */
    fun snapshot(): List<Any> = routes.toList()
}
