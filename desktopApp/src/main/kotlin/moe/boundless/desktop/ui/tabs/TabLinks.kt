package moe.boundless.desktop.ui.tabs

import moe.boundless.core.model.navigation.LinkPage
import moe.boundless.desktop.ui.nav.Route

/** Where a link into the app lands when it names one of the pages of this package. */
internal object TabLinks {
    /** The page [page] opens, or null when it is another area's. */
    fun routeOf(page: LinkPage): Route? =
        when (page) {
            LinkPage.RecentUpdates -> Route.Updates
            LinkPage.Upcoming -> Route.Upcoming
            LinkPage.Statistics -> Route.Stats
            else -> null
        }
}
