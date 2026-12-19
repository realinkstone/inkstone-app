package moe.boundless.kmp.shortcuts

import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.model.navigation.ShellTabs
import moe.boundless.kmp.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ShortcutSpecsTest {
    private fun specs(layout: NavLayout): List<ShortcutSpec> = ShortcutSpecs.of(ShellTabs.shortcutTabs(layout))

    @Test
    fun `the stock layout offers the four stock shortcuts`() {
        assertEquals(
            listOf(AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.History).map { it.storedName },
            specs(NavLayout()).map { it.tabExtra },
        )
    }

    @Test
    fun `the shortcuts follow the reader's order`() {
        val layout = NavLayout().withOrder(listOf(AppTab.History, AppTab.Search, AppTab.Library, AppTab.Browse, AppTab.More))

        assertEquals(listOf("history", "search", "library", "browse"), specs(layout).map { it.tabExtra })
    }

    @Test
    fun `a hidden tab is left out`() {
        val layout = NavLayout().withHidden(AppTab.Search, hide = true)

        assertEquals(listOf("library", "browse", "history"), specs(layout).map { it.tabExtra })
    }

    @Test
    fun `More is never offered`() {
        val layout = NavLayout().withOrder(listOf(AppTab.More, AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.History))

        assertTrue(specs(layout).none { it.tabExtra == AppTab.More.storedName })
        assertEquals(emptyList(), ShortcutSpecs.of(listOf(AppTab.More)))
    }

    @Test
    fun `Library alone is offered when every other tab is hidden`() {
        val layout =
            NavLayout()
                .withHidden(AppTab.Browse, hide = true)
                .withHidden(AppTab.Search, hide = true)
                .withHidden(AppTab.History, hide = true)

        assertEquals(listOf("library"), specs(layout).map { it.tabExtra })
    }

    @Test
    fun `the ids are stable and named for the tab`() {
        assertEquals(
            listOf("tab_library", "tab_browse", "tab_search", "tab_history"),
            specs(NavLayout()).map { it.id },
        )
        assertEquals("tab_library", ShortcutSpecs.idOf(AppTab.Library))
    }

    @Test
    fun `an id does not depend on the order`() {
        val reordered = NavLayout().withOrder(listOf(AppTab.History, AppTab.Search, AppTab.Library, AppTab.Browse, AppTab.More))

        assertEquals(specs(NavLayout()).map { it.id }.toSet(), specs(reordered).map { it.id }.toSet())
    }

    @Test
    fun `each shortcut has the label and the icon of its tab`() {
        val byTab = specs(NavLayout()).associateBy { it.tabExtra }

        assertEquals(R.string.nav_library, byTab.getValue("library").labelRes)
        assertEquals(R.string.nav_browse, byTab.getValue("browse").labelRes)
        assertEquals(R.string.nav_search, byTab.getValue("search").labelRes)
        assertEquals(R.string.nav_history, byTab.getValue("history").labelRes)
        assertEquals(R.drawable.ic_shortcut_library, byTab.getValue("library").iconRes)
        assertEquals(R.drawable.ic_shortcut_browse, byTab.getValue("browse").iconRes)
        assertEquals(R.drawable.ic_shortcut_search, byTab.getValue("search").iconRes)
        assertEquals(R.drawable.ic_shortcut_history, byTab.getValue("history").iconRes)
    }

    @Test
    fun `the extra a shortcut carries reads back as its tab`() {
        for (spec in specs(NavLayout())) {
            assertTrue(AppTab.ofStoredName(spec.tabExtra) != null, spec.tabExtra)
        }
        assertEquals("moe.boundless.kmp.TAB", ShortcutSpecs.EXTRA_TAB)
    }

    @Test
    fun `no two shortcuts share an id or an icon`() {
        val all = specs(NavLayout())

        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.iconRes }.toSet().size)
    }
}
