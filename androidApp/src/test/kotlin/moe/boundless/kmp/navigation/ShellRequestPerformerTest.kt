package moe.boundless.kmp.navigation

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.LinkPage
import moe.boundless.feature.shell.ShellDestination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every case runs with a pushed page already in front, because that is the case that matters (design 12.4 and 12.5). */
class ShellRequestPerformerTest {
    private val stack = FakeBackStack()
    private val selected = mutableListOf<AppTab>()
    private var finished = 0
    private val browsed = mutableListOf<String>()
    private val performer =
        ShellRequestPerformer(
            navigator = stack,
            sidebar = stack,
            selectTab = { tab ->
                selected += tab
                stack.log += "select:${tab.storedName}"
            },
            finish = { finished += 1 },
            openWeb = { browsed += it },
        )

    private val title = SeriesRef("mangadex", "m42")
    private val other = SeriesRef("mangadex", "m43")

    @Test
    fun `showing a tab with a title page in front leaves the tabs and puts the sidebar away`() {
        stack.open(SeriesDest("mangadex", "m1"))

        performer.perform(ShellDestination.ShowTab(AppTab.Library))

        assertEquals(listOf<Any>(TabsDest), stack.snapshot())
        assertEquals(1, stack.snappedClosed)
        assertEquals(0, stack.closed)
    }

    @Test
    fun `showing a tab pops first and then puts the sidebar away`() {
        stack.open(SeriesDest("mangadex", "m1"))
        stack.log.clear()

        performer.perform(ShellDestination.ShowTab(AppTab.History))

        assertEquals(listOf("popToTabs", "snapClosed"), stack.log)
    }

    @Test
    fun `showing a tab does not select it because the holder did`() {
        stack.open(SeriesDest("mangadex", "m1"))

        performer.perform(ShellDestination.ShowTab(AppTab.Search))

        assertTrue(selected.isEmpty())
    }

    @Test
    fun `showing a tab with the Sources page and a catalog in front leaves only the tabs`() {
        stack.open(SourcesDest())
        stack.open(RepoCatalogDest("https://boundless.moe/repo"))

        performer.perform(ShellDestination.ShowTab(AppTab.History))

        assertEquals(listOf<Any>(TabsDest), stack.snapshot())
    }

    @Test
    fun `showing a tab with nothing pushed changes no page`() {
        performer.perform(ShellDestination.ShowTab(AppTab.Browse))

        assertEquals(listOf<Any>(TabsDest), stack.snapshot())
    }

    @Test
    fun `opening a title pushes on top of a title page`() {
        stack.open(title.toDest())

        performer.perform(ShellDestination.OpenSeries(other))

        assertEquals(listOf(TabsDest, title.toDest(), other.toDest()), stack.snapshot())
    }

    @Test
    fun `a double request for the same page pushes one`() {
        performer.perform(ShellDestination.OpenSeries(title))
        performer.perform(ShellDestination.OpenSeries(title))

        assertEquals(listOf(TabsDest, title.toDest()), stack.snapshot())
    }

    @Test
    fun `opening a title from the Navigation page pushes it over that page`() {
        stack.open(NavigationSettingsDest)

        performer.perform(ShellDestination.OpenSeries(title))

        assertEquals(listOf(TabsDest, NavigationSettingsDest, title.toDest()), stack.snapshot())
    }

    @Test
    fun `opening Sources carries the address of the link`() {
        stack.open(title.toDest())

        performer.perform(ShellDestination.OpenSources("https://boundless.moe/repo"))

        assertEquals(listOf(TabsDest, title.toDest(), SourcesDest("https://boundless.moe/repo")), stack.snapshot())
    }

    @Test
    fun `opening Sources without an address pushes the plain page`() {
        performer.perform(ShellDestination.OpenSources())

        assertEquals(listOf(TabsDest, SourcesDest()), stack.snapshot())
    }

    @Test
    fun `a Sources page with another address is a page of its own`() {
        performer.perform(ShellDestination.OpenSources("https://one.example/repo"))
        performer.perform(ShellDestination.OpenSources("https://two.example/repo"))

        assertEquals(2, stack.snapshot().count { it is SourcesDest })
    }

    @Test
    fun `opening the Navigation page pushes it`() {
        stack.open(title.toDest())

        performer.perform(ShellDestination.OpenNavigationSettings)

        assertEquals(listOf(TabsDest, title.toDest(), NavigationSettingsDest), stack.snapshot())
    }

    @Test
    fun `closing the sidebar closes it and leaves the stack as it was`() {
        stack.open(title.toDest())

        performer.perform(ShellDestination.CloseSidebar)

        assertEquals(listOf(TabsDest, title.toDest()), stack.snapshot())
        assertEquals(1, stack.closed)
        assertEquals(0, stack.snappedClosed)
    }

    @Test
    fun `a chapter pushes the reader on top of whatever is there`() {
        stack.open(title.toDest())
        stack.open(SourcesDest())

        performer.perform(ShellDestination.OpenChapter(ChapterRef(title, "c1")))

        assertEquals(listOf(TabsDest, title.toDest(), SourcesDest(), ReaderDest("mangadex", "m42", "c1")), stack.snapshot())
        assertTrue(selected.isEmpty())
    }

    @Test
    fun `a chapter pushes the reader over the tabs`() {
        performer.perform(ShellDestination.OpenChapter(ChapterRef(title, "c1")))

        assertEquals(listOf(TabsDest, ReaderDest("mangadex", "m42", "c1")), stack.snapshot())
        assertEquals(0, stack.snappedClosed)
    }

    @Test
    fun `the same chapter asked for twice opens one reader`() {
        performer.perform(ShellDestination.OpenChapter(ChapterRef(title, "c1")))
        performer.perform(ShellDestination.OpenChapter(ChapterRef(title, "c1")))

        assertEquals(listOf(TabsDest, ReaderDest("mangadex", "m42", "c1")), stack.snapshot())
    }

    @Test
    fun `another chapter over a reader stacks a second reader`() {
        performer.perform(ShellDestination.OpenChapter(ChapterRef(title, "c1")))
        performer.perform(ShellDestination.OpenChapter(ChapterRef(title, "c2")))

        assertEquals(listOf(TabsDest, ReaderDest("mangadex", "m42", "c1"), ReaderDest("mangadex", "m42", "c2")), stack.snapshot())
    }

    @Test
    fun `a thread a link names pushes its comments over whatever is in front`() {
        stack.open(title.toDest())

        performer.perform(ShellDestination.OpenThread("t1"))

        assertEquals(listOf<Any>(TabsDest, title.toDest(), ThreadCommentsDest("t1")), stack.snapshot())
        assertTrue(selected.isEmpty())
    }

    @Test
    fun `the page links of Updates, Upcoming, Statistics and Downloads push their pages`() {
        performer.perform(ShellDestination.OpenPage(LinkPage.RecentUpdates))
        performer.perform(ShellDestination.OpenPage(LinkPage.Upcoming))
        performer.perform(ShellDestination.OpenPage(LinkPage.Statistics))
        performer.perform(ShellDestination.OpenPage(LinkPage.Downloads))

        assertEquals(listOf<Any>(TabsDest, UpdatesDest, UpcomingDest, StatsDest, DownloadsDest), stack.snapshot())
    }

    @Test
    fun `the reader's own profile pushes their Profile page`() {
        stack.open(title.toDest())

        performer.perform(ShellDestination.OpenProfile("reader", own = true))

        assertEquals(listOf<Any>(TabsDest, title.toDest(), ProfileDest), stack.snapshot())
        assertTrue(browsed.isEmpty())
        assertTrue(selected.isEmpty())
    }

    @Test
    fun `someone else's profile opens its public page in a browser and leaves the stack`() {
        stack.open(title.toDest())

        performer.perform(ShellDestination.OpenProfile("some one"))

        assertEquals(listOf("https://boundless.moe/u/some%20one"), browsed)
        assertEquals(listOf<Any>(TabsDest, title.toDest()), stack.snapshot())
        assertTrue(selected.isEmpty())
    }

    @Test
    fun `showing More from a catalog pushed over Sources leaves the tabs and selects More once`() {
        stack.open(SourcesDest())
        stack.open(RepoCatalogDest("https://boundless.moe/repo"))
        stack.log.clear()

        performer.showTab(AppTab.More)

        assertEquals(listOf<Any>(TabsDest), stack.snapshot())
        assertEquals(listOf(AppTab.More), selected)
        assertEquals(listOf("popToTabs", "snapClosed", "select:settings"), stack.log)
    }

    @Test
    fun `showing a tab from a page pushed from Browse works the same`() {
        stack.open(RepoCatalogDest("https://boundless.moe/repo"))

        performer.showTab(AppTab.More)

        assertEquals(listOf<Any>(TabsDest), stack.snapshot())
        assertEquals(listOf(AppTab.More), selected)
    }

    @Test
    fun `exiting finishes the activity and leaves the stack as it was`() {
        stack.open(title.toDest())

        performer.perform(ShellDestination.ExitApp)

        assertEquals(1, finished)
        assertEquals(listOf(TabsDest, title.toDest()), stack.snapshot())
    }

    @Test
    fun `no other request finishes the activity`() {
        performer.perform(ShellDestination.ShowTab(AppTab.Library))
        performer.perform(ShellDestination.CloseSidebar)
        performer.perform(ShellDestination.OpenSeries(title))

        assertEquals(0, finished)
    }
}
