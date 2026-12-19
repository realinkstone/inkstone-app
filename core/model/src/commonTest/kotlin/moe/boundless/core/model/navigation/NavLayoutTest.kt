package moe.boundless.core.model.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The Flutter `NavLayoutStore` rules and the tab layout cases of `nav_layout_shell_test`, over the value. */
class NavLayoutTest {
    private val stock = listOf(AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.History, AppTab.More)
    private val extras = listOf(AppTab.Updates, AppTab.Upcoming, AppTab.Stats, AppTab.Community)

    // The order of every tab when the stock five are in [first] order: the extras sit in front of More.
    private fun everyTab(vararg first: AppTab): List<AppTab> {
        val order = first.toMutableList()
        for (tab in AppTab.Default) {
            if (tab !in
                order
            ) {
                if (tab.isOptional && AppTab.More in order) {
                    order.add(order.indexOf(AppTab.More), tab)
                } else {
                    order.add(tab)
                }
            }
        }
        return order
    }

    @Test
    fun `a fresh layout shows the five tabs in the stock order and keeps the extras off`() {
        val layout = NavLayout()

        assertEquals(stock, layout.visibleTabs)
        assertEquals(AppTab.Default, layout.tabOrder)
        assertEquals(AppTab.OffByDefault, layout.hidden)
        assertTrue(extras.all(layout::isHidden))
        assertFalse(layout.isCustom)
        assertFalse(layout.hideBarOnScroll)
        assertFalse(layout.continueButton)
        assertFalse(layout.confirmExit)
    }

    @Test
    fun `a custom order is the order the shell shows`() {
        val layout = NavLayout().withOrder(listOf(AppTab.History, AppTab.Library, AppTab.More, AppTab.Browse, AppTab.Search))

        assertEquals(listOf(AppTab.History, AppTab.Library, AppTab.More, AppTab.Browse, AppTab.Search), layout.visibleTabs)
        assertTrue(layout.isCustom)
    }

    @Test
    fun `a hidden tab leaves the visible tabs and keeps its place in the order`() {
        val layout = NavLayout().withHidden(AppTab.Search, true).withHidden(AppTab.History, true)

        assertEquals(listOf(AppTab.Library, AppTab.Browse, AppTab.More), layout.visibleTabs)
        assertEquals(AppTab.Default, layout.tabOrder)
        assertTrue(layout.isHidden(AppTab.Search))
        assertTrue(layout.isCustom)
    }

    @Test
    fun `showing a hidden tab puts it back where it was`() {
        val hidden = NavLayout().withHidden(AppTab.Browse, true)

        assertEquals(stock, hidden.withHidden(AppTab.Browse, false).visibleTabs)
    }

    @Test
    fun `Library and More can never be hidden`() {
        val layout = NavLayout().withHidden(AppTab.Library, true).withHidden(AppTab.More, true)

        assertEquals(stock, layout.visibleTabs)
        assertFalse(layout.isHidden(AppTab.Library))
        assertFalse(layout.isHidden(AppTab.More))
        assertFalse(layout.isCustom)
    }

    @Test
    fun `a copy that holds Library or More as hidden still shows them`() {
        val layout = NavLayout(hidden = setOf(AppTab.Library, AppTab.More, AppTab.Browse) + AppTab.OffByDefault)

        assertEquals(listOf(AppTab.Library, AppTab.Search, AppTab.History, AppTab.More), layout.visibleTabs)
        assertEquals(listOf("browse", "updates", "upcoming", "stats", "community"), layout.storedHidden)
    }

    @Test
    fun `an order with repeats and missing tabs is repaired`() {
        val layout = NavLayout().withOrder(listOf(AppTab.Search, AppTab.Search, AppTab.Library))

        assertEquals(everyTab(AppTab.Search, AppTab.Library, AppTab.Browse, AppTab.History, AppTab.More), layout.tabOrder)
    }

    @Test
    fun `a copy built with a bad order still lists every tab once`() {
        val layout = NavLayout(order = listOf(AppTab.More, AppTab.More))

        assertEquals(listOf(AppTab.More, AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.History), layout.visibleTabs)
        assertEquals(extras.size + stock.size, layout.tabOrder.size)
    }

    @Test
    fun `moving a tab down puts it at the new place once it is out of the old one`() {
        val moved = NavLayout().moved(oldIndex = 0, newIndex = 2)

        assertEquals(everyTab(AppTab.Browse, AppTab.Search, AppTab.Library, AppTab.History, AppTab.More), moved.tabOrder)
    }

    @Test
    fun `moving a tab up works the same way`() {
        val moved = NavLayout().moved(oldIndex = 3, newIndex = 1)

        assertEquals(everyTab(AppTab.Library, AppTab.History, AppTab.Browse, AppTab.Search, AppTab.More), moved.tabOrder)
    }

    @Test
    fun `a move past the end is pulled in`() {
        val moved = NavLayout().moved(oldIndex = 1, newIndex = 99)

        assertEquals(AppTab.Browse, moved.tabOrder.last())
        assertEquals(
            everyTab(AppTab.Library, AppTab.Search, AppTab.History).take(3) +
                listOf(AppTab.Updates, AppTab.Upcoming, AppTab.Stats, AppTab.Community, AppTab.More, AppTab.Browse),
            moved.tabOrder,
        )
    }

    @Test
    fun `a move from outside the list changes nothing`() {
        val layout = NavLayout()

        assertSame(layout, layout.moved(oldIndex = -1, newIndex = 0))
        assertSame(layout, layout.moved(oldIndex = AppTab.entries.size, newIndex = 0))
    }

    @Test
    fun `a move to the front lands first`() {
        assertEquals(AppTab.Search, NavLayout().moved(oldIndex = 2, newIndex = -4).tabOrder.first())
    }

    @Test
    fun `restoring the tabs keeps the switches`() {
        val layout =
            NavLayout(hideBarOnScroll = true, continueButton = true, confirmExit = true)
                .moved(0, 3)
                .withHidden(AppTab.Browse, true)

        val restored = layout.withTabsRestored()

        assertEquals(stock, restored.visibleTabs)
        assertFalse(restored.isCustom)
        assertTrue(restored.hideBarOnScroll)
        assertTrue(restored.continueButton)
        assertTrue(restored.confirmExit)
    }

    @Test
    fun `stored names drop what this build does not know and repair the rest`() {
        val order = NavLayout.orderOfNames(listOf("history", "nonsense", "history", "library"))

        assertEquals(everyTab(AppTab.History, AppTab.Library, AppTab.Browse, AppTab.Search), order)
        assertEquals(AppTab.Default, NavLayout.orderOfNames(null))
        assertEquals(AppTab.Default, NavLayout.orderOfNames(emptyList()))
    }

    @Test
    fun `stored hidden names drop unknown names and the tabs that cannot hide`() {
        val hidden = NavLayout.hiddenOfNames(listOf("search", "library", "settings", "nonsense", "history"))

        assertEquals(setOf(AppTab.Search, AppTab.History), hidden)
        assertEquals(emptySet(), NavLayout.hiddenOfNames(null))
    }

    @Test
    fun `More is stored under the Flutter name settings`() {
        assertEquals("settings", AppTab.More.storedName)
        assertEquals(AppTab.More, AppTab.ofStoredName("settings"))
        assertNull(AppTab.ofStoredName("more"))
        assertNull(AppTab.ofStoredName(null))
    }

    @Test
    fun `a layout survives being stored and read back`() {
        val layout =
            NavLayout(hideBarOnScroll = true, confirmExit = true)
                .withOrder(listOf(AppTab.History, AppTab.Library, AppTab.More, AppTab.Browse, AppTab.Search))
                .withHidden(AppTab.Browse, true)

        val read =
            NavLayout.ofStored(
                order = layout.storedOrder,
                hidden = layout.storedHidden,
                hideBarOnScroll = layout.hideBarOnScroll,
                continueButton = layout.continueButton,
                confirmExit = layout.confirmExit,
            )

        assertEquals(layout.visibleTabs, read.visibleTabs)
        assertEquals(layout.tabOrder, read.tabOrder)
        assertEquals(setOf(AppTab.Browse) + AppTab.OffByDefault, read.hidden)
        assertTrue(read.hideBarOnScroll)
        assertTrue(read.confirmExit)
        assertFalse(read.continueButton)
    }

    @Test
    fun `nothing stored reads as the default layout`() {
        assertEquals(
            NavLayout(),
            NavLayout.ofStored(order = null, hidden = null, hideBarOnScroll = false, continueButton = false, confirmExit = false),
        )
    }

    @Test
    fun `an extra the reader turned on shows in front of More and stays on after a round trip`() {
        val layout = NavLayout().withHidden(AppTab.Updates, false)

        assertEquals(listOf(AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.History, AppTab.Updates, AppTab.More), layout.visibleTabs)
        assertTrue(layout.isCustom)
        val read =
            NavLayout.ofStored(
                layout.storedOrder,
                layout.storedHidden,
                hideBarOnScroll = false,
                continueButton = false,
                confirmExit = false,
            )
        assertEquals(layout.visibleTabs, read.visibleTabs)
        assertFalse(read.isHidden(AppTab.Updates))
        assertTrue(read.isHidden(AppTab.Upcoming))
    }

    @Test
    fun `a layout stored before the extras existed keeps them off and More last`() {
        val read =
            NavLayout.ofStored(
                order = listOf("history", "library", "browse", "search", "settings"),
                hidden = listOf("browse"),
                hideBarOnScroll = false,
                continueButton = false,
                confirmExit = false,
            )

        assertEquals(listOf(AppTab.History, AppTab.Library, AppTab.Search, AppTab.More), read.visibleTabs)
        assertEquals(AppTab.More, read.tabOrder.last())
        assertTrue(extras.all(read::isHidden))
    }

    @Test
    fun `a layout stored before Community existed reads it hidden and before More`() {
        val read =
            NavLayout.ofStored(
                order = listOf("library", "browse", "search", "history", "updates", "upcoming", "stats", "settings"),
                hidden = emptyList(),
                hideBarOnScroll = false,
                continueButton = false,
                confirmExit = false,
            )

        assertTrue(read.isHidden(AppTab.Community))
        assertFalse(read.isHidden(AppTab.Stats))
        assertEquals(AppTab.More, read.tabOrder.last())
        assertEquals(read.tabOrder.indexOf(AppTab.More) - 1, read.tabOrder.indexOf(AppTab.Community))
        assertFalse(AppTab.Community in read.visibleTabs)
    }

    @Test
    fun `restoring the tabs turns the extras off again`() {
        val restored = NavLayout().withHidden(AppTab.Upcoming, false).withTabsRestored()

        assertEquals(stock, restored.visibleTabs)
        assertFalse(restored.isCustom)
    }

    // A bar holds BAR_CAPACITY tabs, so a tab joins it by taking the place of one that is shown.

    @Test
    fun `a layout within the bar's capacity is drawn as it is`() {
        val layout = NavLayout()

        assertEquals(stock, layout.barTabs())
        assertTrue(layout.leftOut().isEmpty())
        assertSame(layout, layout.capped())
    }

    @Test
    fun `a sixth shown tab is left out of the bar and Library and More stay`() {
        val layout = NavLayout().withHidden(AppTab.Updates, false)

        assertEquals(6, layout.visibleTabs.size)
        assertEquals(stock, layout.barTabs())
        assertEquals(listOf(AppTab.Updates), layout.leftOut())
    }

    @Test
    fun `the bar keeps the first tabs in the reader's order and Library and More wherever they are`() {
        val layout =
            NavLayout(
                order =
                    listOf(
                        AppTab.Updates,
                        AppTab.Upcoming,
                        AppTab.Stats,
                        AppTab.Library,
                        AppTab.Browse,
                        AppTab.Search,
                        AppTab.History,
                        AppTab.Community,
                        AppTab.More,
                    ),
                hidden = emptySet(),
            )

        assertEquals(listOf(AppTab.Updates, AppTab.Upcoming, AppTab.Stats, AppTab.Library, AppTab.More), layout.barTabs())
        assertEquals(listOf(AppTab.Browse, AppTab.Search, AppTab.History, AppTab.Community), layout.leftOut())
    }

    @Test
    fun `a capacity that cannot hold Library and More still keeps them`() {
        val layout = NavLayout(hidden = emptySet())

        assertEquals(layout.visibleTabs, layout.barTabs(capacity = AppTab.entries.size))
        assertEquals(listOf(AppTab.Library, AppTab.More), layout.barTabs(capacity = 2))
        assertEquals(listOf(AppTab.Library, AppTab.More), layout.barTabs(capacity = 0))
    }

    @Test
    fun `capping hides what the bar leaves out and keeps the order`() {
        val layout = NavLayout(hidden = emptySet())

        val capped = layout.capped()

        assertEquals(stock, capped.visibleTabs)
        assertEquals(layout.tabOrder, capped.tabOrder)
        assertEquals(AppTab.OffByDefault, capped.hidden)
        assertTrue(capped.leftOut().isEmpty())
        assertSame(capped, capped.capped())
    }

    @Test
    fun `replacing a tab trades places with it so the bar keeps its count and the new tab takes the old place`() {
        val replaced = NavLayout().withReplaced(tab = AppTab.Updates, replaced = AppTab.History)

        assertEquals(
            listOf(
                AppTab.Library,
                AppTab.Browse,
                AppTab.Search,
                AppTab.Updates,
                AppTab.History,
                AppTab.Upcoming,
                AppTab.Stats,
                AppTab.Community,
                AppTab.More,
            ),
            replaced.tabOrder,
        )
        assertEquals(listOf(AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.Updates, AppTab.More), replaced.visibleTabs)
        assertFalse(replaced.isHidden(AppTab.Updates))
        assertTrue(replaced.isHidden(AppTab.History))
        assertTrue(replaced.leftOut().isEmpty())
    }

    @Test
    fun `a replacement that is not a hidden tab for a shown one changes nothing`() {
        val layout = NavLayout()

        assertSame(layout, layout.withReplaced(AppTab.Updates, AppTab.Upcoming), "both hidden")
        assertSame(layout, layout.withReplaced(AppTab.Browse, AppTab.History), "both shown")
        assertSame(layout, layout.withReplaced(AppTab.Updates, AppTab.Updates), "a tab for itself")
        assertSame(layout, layout.withReplaced(AppTab.Updates, AppTab.Library), "Library stays")
        assertSame(layout, layout.withReplaced(AppTab.Updates, AppTab.More), "More stays")
        assertSame(layout, layout.withReplaced(AppTab.Library, AppTab.Browse), "Library is never the new tab")
    }
}
