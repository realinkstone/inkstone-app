package moe.boundless.core.model.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The tab resolution cases of the Flutter `nav_layout_shell_test`, over the shared rules. */
class ShellTabsTest {
    private val layout = NavLayout()

    @Test
    fun `the resolver keeps every tab addressable`() {
        val tabs = layout.visibleTabs

        assertEquals(AppTab.entries.filterNot { it.isOptional }, tabs)
        AppTab.entries.forEach { assertEquals(tabs.indexOf(it).takeIf { at -> at >= 0 }, ShellTabs.indexOf(tabs, it)) }
    }

    @Test
    fun `a hidden tab has no place and the others close up`() {
        val tabs = layout.withHidden(AppTab.Browse, true).visibleTabs

        assertNull(ShellTabs.indexOf(tabs, AppTab.Browse))
        assertEquals(1, ShellTabs.indexOf(tabs, AppTab.Search))
    }

    @Test
    fun `the selected tab survives a reorder`() {
        val tabs = layout.withOrder(listOf(AppTab.More, AppTab.History, AppTab.Browse, AppTab.Library, AppTab.Search)).visibleTabs

        assertEquals(AppTab.Browse, ShellTabs.resolve(AppTab.Browse, tabs))
        assertEquals(2, ShellTabs.indexOf(tabs, AppTab.Browse))
    }

    @Test
    fun `hiding the selected tab falls back to Library`() {
        val tabs = layout.withHidden(AppTab.History, true).visibleTabs

        assertEquals(AppTab.Library, ShellTabs.resolve(AppTab.History, tabs))
    }

    @Test
    fun `Library is the fallback wherever it sits in the order`() {
        val tabs = layout.withOrder(listOf(AppTab.History, AppTab.Library, AppTab.More, AppTab.Browse, AppTab.Search)).visibleTabs

        assertEquals(AppTab.Library, ShellTabs.resolve(AppTab.Library, tabs))
        assertEquals(AppTab.Library, ShellTabs.resolve(AppTab.Search, listOf(AppTab.History, AppTab.Library)))
    }

    @Test
    fun `a request for a hidden tab is ignored and a request for a shown one is taken`() {
        val tabs = layout.withHidden(AppTab.History, true).visibleTabs

        assertNull(ShellTabs.accept(AppTab.History, tabs))
        assertEquals(AppTab.Browse, ShellTabs.accept(AppTab.Browse, tabs))
    }

    @Test
    fun `a request for a tab that follows the custom order is taken`() {
        val tabs = layout.withOrder(listOf(AppTab.More, AppTab.Library, AppTab.History, AppTab.Browse, AppTab.Search)).visibleTabs

        assertEquals(AppTab.More, ShellTabs.accept(AppTab.More, tabs))
    }

    @Test
    fun `a link to a hidden tab lands on Library`() {
        for (tab in listOf(AppTab.Browse, AppTab.Search, AppTab.History)) {
            assertEquals(AppTab.Library, ShellTabs.landing(tab, layout.withHidden(tab, true)))
        }
    }

    @Test
    fun `a link to a shown tab lands there and Library and More are never redirected`() {
        assertEquals(AppTab.History, ShellTabs.landing(AppTab.History, layout))
        assertEquals(AppTab.Library, ShellTabs.landing(AppTab.Library, layout.withHidden(AppTab.Library, true)))
        assertEquals(AppTab.More, ShellTabs.landing(AppTab.More, layout.withHidden(AppTab.More, true)))
    }

    @Test
    fun `shortcuts follow the visible order and leave out hidden tabs and More`() {
        val shortcuts =
            layout
                .withOrder(listOf(AppTab.History, AppTab.More, AppTab.Library, AppTab.Search, AppTab.Browse))
                .withHidden(AppTab.Search, true)

        assertEquals(listOf(AppTab.History, AppTab.Library, AppTab.Browse), ShellTabs.shortcutTabs(shortcuts))
    }

    @Test
    fun `shortcuts default to the four stock ones`() {
        assertEquals(listOf(AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.History), ShellTabs.shortcutTabs(layout))
    }

    @Test
    fun `Command digits follow the shown tabs`() {
        val tabs =
            layout
                .withOrder(
                    listOf(AppTab.Library, AppTab.History, AppTab.Browse, AppTab.Search, AppTab.More),
                ).withHidden(AppTab.Browse, true)
                .visibleTabs

        assertEquals(listOf(AppTab.Library, AppTab.History, AppTab.Search, AppTab.More), tabs)
        assertEquals(AppTab.History, ShellTabs.tabForCommandDigit(tabs, 2))
        assertEquals(AppTab.Search, ShellTabs.tabForCommandDigit(tabs, 3))
        assertEquals(AppTab.More, ShellTabs.tabForCommandDigit(tabs, 4))
        assertNull(ShellTabs.tabForCommandDigit(tabs, 5))
        assertNull(ShellTabs.tabForCommandDigit(tabs, 0))
    }

    @Test
    fun `a tab at an index has the next digit`() {
        assertEquals(1, ShellTabs.commandDigit(0))
        assertEquals(5, ShellTabs.commandDigit(4))
        assertNull(ShellTabs.commandDigit(9))
        assertNull(ShellTabs.commandDigit(-1))
    }
}
