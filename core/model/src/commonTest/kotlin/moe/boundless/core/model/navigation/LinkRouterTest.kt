package moe.boundless.core.model.navigation

import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals

/** What each link does once the layout and the signed in reader are known: the `DeepLinkEffects` cases of the Flutter tests. */
class LinkRouterTest {
    private val layout = NavLayout()

    private fun route(
        link: String,
        layout: NavLayout = this.layout,
        username: String? = null,
    ): LinkRoute = LinkRouter.route(AppLinkParser.parse(link), layout, username)

    @Test
    fun `the friends link routes to the friends segment`() {
        assertEquals(LinkRoute.OpenFriends, route("boundless://friends"))
    }

    @Test
    fun `a shown tab is requested`() {
        assertEquals(LinkRoute.SwitchTab(AppTab.History), route("boundless://history"))
        assertEquals(LinkRoute.SwitchTab(AppTab.Library), route("boundless://library"))
    }

    @Test
    fun `a hidden tab lands on the Library`() {
        for ((link, tab) in listOf(
            "boundless://browse" to AppTab.Browse,
            "boundless://search" to AppTab.Search,
            "boundless://history" to AppTab.History,
        )) {
            assertEquals(LinkRoute.SwitchTab(AppTab.Library), route(link, layout.withHidden(tab, true)), link)
        }
    }

    @Test
    fun `a search link opens the Search tab or the Library when it is hidden`() {
        assertEquals(LinkRoute.SearchFor("Tower of God", AppTab.Search), route("boundless://search?q=Tower%20of%20God"))
        assertEquals(
            LinkRoute.SearchFor("Tower of God", AppTab.Library),
            route("boundless://search?q=Tower%20of%20God", layout.withHidden(AppTab.Search, true)),
        )
    }

    @Test
    fun `a title link opens its page`() {
        assertEquals(LinkRoute.OpenSeries(SeriesRef("a", "b")), route("boundless://series?ext=a&manga=b"))
        assertEquals(LinkRoute.OpenSeries(SeriesRef("a", "b")), route("boundless://manga/a/b"))
    }

    @Test
    fun `an add repository link opens Sources with the address and adds nothing`() {
        assertEquals(LinkRoute.AddRepository("https://r.example/x"), route("boundless://add-repo?url=https%3A%2F%2Fr.example%2Fx"))
    }

    @Test
    fun `screen links open their pages`() {
        assertEquals(LinkRoute.OpenPage(LinkPage.RecentUpdates), route("boundless://updates"))
        assertEquals(LinkRoute.OpenPage(LinkPage.Downloads), route("boundless://downloads"))
        assertEquals(LinkRoute.OpenPage(LinkPage.Statistics), route("boundless://stats"))
    }

    @Test
    fun `profile opens the signed in profile`() {
        assertEquals(LinkRoute.OpenProfile("some name", own = true), route("boundless://profile", username = "some name"))
    }

    @Test
    fun `a public profile link to the signed in reader is their own whatever the case`() {
        assertEquals(LinkRoute.OpenProfile("Me", own = true), route("https://boundless.moe/u/Me", username = "me"))
    }

    @Test
    fun `the public page of a profile escapes the name as one path segment`() {
        assertEquals("https://boundless.moe/u/ann_1", WebPages.profile("ann_1"))
        assertEquals("https://boundless.moe/u/a%20b%2Fc%3F", WebPages.profile("a b/c?"))
        assertEquals("https://boundless.moe/u/caf%C3%A9", WebPages.profile("café"))
    }

    @Test
    fun `profile signed out falls back to the More tab`() {
        assertEquals(LinkRoute.SwitchTab(AppTab.More), route("boundless://profile"))
        assertEquals(LinkRoute.SwitchTab(AppTab.More), route("boundless://profile", username = " "))
    }

    @Test
    fun `a named public profile opens that profile whoever is signed in`() {
        assertEquals(LinkRoute.OpenProfile("reader"), route("https://boundless.moe/u/reader", username = "me"))
        assertEquals(LinkRoute.OpenProfile("reader"), route("https://boundless.moe/u/reader"))
    }

    @Test
    fun `continue asks the shell to resume`() {
        assertEquals(LinkRoute.ResumeReading, route("boundless://continue"))
    }

    @Test
    fun `a comment thread link opens the thread`() {
        assertEquals(LinkRoute.OpenThread("t1"), route("https://boundless.moe/series/t1"))
    }

    @Test
    fun `a tracker return goes to the tracking slice untouched`() {
        val route = route("boundless://auth/anilist?code=abc&state=s")

        assertEquals(
            LinkRoute.CompleteTrackerSignIn(AppLink.TrackerCallback("anilist", "abc", null, "s", null)),
            route,
        )
    }

    @Test
    fun `an ignored link only writes to the log`() {
        assertEquals(
            LinkRoute.Ignore("Ignored an unrecognized boundless:// link: boundless://nothing"),
            route("boundless://nothing"),
        )
    }
}
