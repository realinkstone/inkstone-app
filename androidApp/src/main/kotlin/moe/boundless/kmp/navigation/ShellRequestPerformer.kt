package moe.boundless.kmp.navigation

import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.LinkPage
import moe.boundless.core.model.navigation.WebPages
import moe.boundless.feature.shell.ShellDestination

/** What the shell can do to the back stack. The real one drives a `NavController`; a test drives a list of routes. */
internal interface ShellNavigator {
    /** Pushes [route] over whatever is in front. The page already on top, with the same arguments, is not pushed twice. */
    fun open(route: Any)

    /** Pops every pushed page and leaves [TabsDest] in front. */
    fun popToTabs()

    /** Leaves the page in front. */
    fun back()

    /**
     * Leaves the page in front and shows [route] in its place. When the page below is already [route] this only leaves, so the
     * reader that asks for its series never stacks a second copy of the page it was opened from.
     */
    fun replaceFront(route: Any)
}

/** The sidebar that slides over the tabs, as far as a request needs to reach it. */
internal interface SidebarHandle {
    /** Puts the sidebar away at once, without a motion. A sidebar that is not open stays as it is. */
    fun snapClosed()

    /** Closes the sidebar with its motion. */
    fun close()
}

/**
 * Performs what the shell holder asks for ([ShellDestination]) on the back stack and the sidebar. Pure over its four parts so a
 * JVM test drives it with a list of routes: the request effect that calls it lives in `AppShell`, above the `NavHost`, so it runs
 * whatever page is in front and a link never waits for the reader to back out of a pushed page (design 12.4 and 12.5). A push is
 * skipped only when the page in front is the same route with the same arguments, so a series opened over a series stacks.
 *
 * [selectTab] sends the holder the tab to show, [finish] leaves the app and [openWeb] opens a page of the website in a browser.
 */
internal class ShellRequestPerformer(
    private val navigator: ShellNavigator,
    private val sidebar: SidebarHandle,
    private val selectTab: (AppTab) -> Unit,
    private val finish: () -> Unit,
    private val openWeb: (String) -> Unit = {},
) {
    /** Does what [destination] says. A destination whose slice is not built is accepted and does nothing. */
    fun perform(destination: ShellDestination) {
        when (destination) {
            // The holder selected the tab before it made the request, so there is no select here.
            is ShellDestination.ShowTab -> {
                popAndPutSidebarAway()
            }

            is ShellDestination.OpenSeries -> {
                navigator.open(destination.series.toDest())
            }

            // The Continue Reading button and boundless://continue: the reader goes over whatever is in front, tabs or a pushed page.
            is ShellDestination.OpenChapter -> {
                navigator.open(destination.chapter.toDest())
            }

            is ShellDestination.OpenSources -> {
                navigator.open(SourcesDest(destination.prefillRepoUrl))
            }

            ShellDestination.OpenNavigationSettings -> {
                navigator.open(NavigationSettingsDest)
            }

            // The reader's own profile is their Profile page; anyone else's is its public page on the website.
            is ShellDestination.OpenProfile -> {
                if (destination.own) navigator.open(ProfileDest) else openWeb(WebPages.profile(destination.username))
            }

            ShellDestination.CloseSidebar -> {
                sidebar.close()
            }

            ShellDestination.ExitApp -> {
                finish()
            }

            is ShellDestination.OpenPage -> {
                when (destination.page) {
                    LinkPage.RecentUpdates -> navigator.open(UpdatesDest)
                    LinkPage.Upcoming -> navigator.open(UpcomingDest)
                    LinkPage.Statistics -> navigator.open(StatsDest)
                    LinkPage.Downloads -> navigator.open(DownloadsDest)
                }
            }

            is ShellDestination.OpenThread -> {
                navigator.open(ThreadCommentsDest(destination.threadId))
            }
        }
    }

    /**
     * Sends the reader to [tab] from a page that asks for it, such as the repository catalog's Open Settings: every pushed page is
     * popped, a sidebar that slid over is put away, and then the tab is selected, because no holder request selected it for this.
     */
    fun showTab(tab: AppTab) {
        popAndPutSidebarAway()
        selectTab(tab)
    }

    private fun popAndPutSidebarAway() {
        navigator.popToTabs()
        sidebar.snapClosed()
    }
}
