package moe.boundless.feature.shell

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.model.navigation.SidebarPreference
import moe.boundless.data.testing.FakeNavLayoutPreferences
import moe.boundless.data.testing.FakeSidebarPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Navigation page over fakes: the Flutter `NavigationScreen` and `NavLayoutStore` behavior, as events. */
@OptIn(ExperimentalCoroutinesApi::class)
class NavigationSettingsViewModelTest {
    private class Page(
        layout: NavLayout = NavLayout(),
        preference: SidebarPreference = SidebarPreference.Auto,
        private val docked: Boolean = false,
        private val layers: Boolean = false,
    ) {
        val layout = FakeNavLayoutPreferences(layout)
        val sidebar = FakeSidebarPreferences(preference)
        private val store = newStore()

        val viewModel: NavigationSettingsViewModel by lazy {
            val factory =
                viewModelFactory {
                    addInitializer(NavigationSettingsViewModel::class) {
                        NavigationSettingsViewModel(this@Page.layout, this@Page.sidebar, docked, layers)
                    }
                }
            ViewModelProvider.create(store, factory)[NavigationSettingsViewModel::class]
        }

        val state: NavigationSettingsUiState get() = viewModel.state.value

        fun send(event: NavigationSettingsEvent) = viewModel.onEvent(event)

        fun leave() = store.clear()
    }

    private fun TestScope.opened(page: Page): Page {
        page.viewModel
        advanceUntilIdle()
        return page
    }

    private fun Page.tabs(): List<AppTab> = state.rows.map { it.tab }

    private fun Page.hiddenTabs(): Set<AppTab> =
        state.rows
            .filter { it.hidden }
            .map { it.tab }
            .toSet()

    // The extras sit in front of More, so the order the stock five were moved to reads with them in the middle.
    private fun withExtras(vararg stock: AppTab): List<AppTab> =
        stock.filterNot { it == AppTab.More } + AppTab.Updates + AppTab.Upcoming + AppTab.Stats + AppTab.Community + AppTab.More

    @Test
    fun `a fresh install lists the five tabs shown and nothing custom`() =
        runShellTest {
            val page = opened(Page())

            assertTrue(page.state.isLoaded)
            assertEquals(AppTab.Default, page.tabs())
            assertEquals(AppTab.OffByDefault, page.hiddenTabs())
            assertFalse(page.state.isCustom)
            assertEquals(SidebarPreference.Auto, page.state.sidebarPreference)
        }

    @Test
    fun `only Library and More are locked`() =
        runShellTest {
            val page = opened(Page())

            assertEquals(
                listOf(AppTab.Library, AppTab.More),
                page.state.rows
                    .filter { it.locked }
                    .map { it.tab },
            )
        }

    @Test
    fun `a move reorders the list and marks the layout custom`() =
        runShellTest {
            val page = opened(Page())

            page.send(NavigationSettingsEvent.MoveTab(oldIndex = 0, newIndex = 2))
            advanceUntilIdle()

            assertEquals(withExtras(AppTab.Browse, AppTab.Search, AppTab.Library, AppTab.History), page.tabs())
            assertTrue(page.state.isCustom)
        }

    @Test
    fun `move up and move down are one place and stop at the ends`() =
        runShellTest {
            val page = opened(Page())

            page.send(NavigationSettingsEvent.MoveTabDown(AppTab.Library))
            advanceUntilIdle()
            assertEquals(withExtras(AppTab.Browse, AppTab.Library, AppTab.Search, AppTab.History), page.tabs())

            page.send(NavigationSettingsEvent.MoveTabUp(AppTab.Search))
            advanceUntilIdle()
            assertEquals(withExtras(AppTab.Browse, AppTab.Search, AppTab.Library, AppTab.History), page.tabs())

            page.send(NavigationSettingsEvent.MoveTabUp(AppTab.Browse))
            page.send(NavigationSettingsEvent.MoveTabDown(AppTab.More))
            advanceUntilIdle()
            assertEquals(withExtras(AppTab.Browse, AppTab.Search, AppTab.Library, AppTab.History), page.tabs())
        }

    @Test
    fun `hiding a tab keeps its row and marks it hidden`() =
        runShellTest {
            val page = opened(Page())

            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.Search, true))
            advanceUntilIdle()

            assertEquals(AppTab.Default, page.tabs())
            assertTrue(
                page.state.rows
                    .single { it.tab == AppTab.Search }
                    .hidden,
            )
            assertTrue(page.state.isCustom)
        }

    @Test
    fun `Library and More ignore a request to hide them`() =
        runShellTest {
            val page = opened(Page())

            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.Library, true))
            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.More, true))
            advanceUntilIdle()

            assertEquals(AppTab.OffByDefault, page.hiddenTabs())
            assertFalse(page.state.isCustom)
        }

    @Test
    fun `restoring the default tabs brings back the order and the hidden tabs and keeps the switches`() =
        runShellTest {
            val page = opened(Page(NavLayout(confirmExit = true).moved(0, 3).withHidden(AppTab.Browse, true)))
            assertTrue(page.state.isCustom)

            page.send(NavigationSettingsEvent.RestoreDefaultTabs)
            advanceUntilIdle()

            assertEquals(AppTab.Default, page.tabs())
            assertFalse(page.state.isCustom)
            assertTrue(page.state.confirmExit)
        }

    @Test
    fun `each switch is stored and leaves the tabs alone`() =
        runShellTest {
            val page = opened(Page(NavLayout().moved(0, 1)))

            page.send(NavigationSettingsEvent.SetHideBarOnScroll(true))
            page.send(NavigationSettingsEvent.SetContinueButton(true))
            page.send(NavigationSettingsEvent.SetConfirmExit(true))
            advanceUntilIdle()

            assertTrue(page.state.hideBarOnScroll)
            assertTrue(page.state.continueButton)
            assertTrue(page.state.confirmExit)
            assertEquals(AppTab.Browse, page.tabs().first())
            assertTrue(page.layout.current.hideBarOnScroll)
        }

    @Test
    fun `the sidebar choice is stored`() =
        runShellTest {
            val page = opened(Page())

            page.send(NavigationSettingsEvent.SetSidebarPreference(SidebarPreference.Shown))
            advanceUntilIdle()

            assertEquals(SidebarPreference.Shown, page.state.sidebarPreference)
            assertEquals(SidebarPreference.Shown, page.sidebar.current)
        }

    @Test
    fun `a write finishes when the reader leaves the page`() =
        runShellTest {
            val page = opened(Page())

            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.History, true))
            page.leave()
            advanceUntilIdle()

            assertTrue(page.layout.current.isHidden(AppTab.History))
        }

    @Test
    fun `a change made elsewhere reaches the page`() =
        runShellTest {
            val page = opened(Page())

            page.layout.update { it.withHidden(AppTab.Browse, true) }
            advanceUntilIdle()

            assertTrue(
                page.state.rows
                    .single { it.tab == AppTab.Browse }
                    .hidden,
            )
        }

    // A bar holds five tabs, so turning a tab on while it is full is a replacement, never an addition.

    @Test
    fun `a bar page says how many tabs the bar holds and how many are shown`() =
        runShellTest {
            val page = opened(Page())

            assertEquals(NavLayout.BAR_CAPACITY, page.state.capacity)
            assertEquals(5, page.state.shownCount)
            assertNull(page.state.replacement)
            assertTrue(page.state.rows.none { it.leftOut })
        }

    @Test
    fun `a page with layers turns a tab on without asking and marks the tabs past the bar as left out`() =
        runShellTest {
            val page = opened(Page(layers = true))

            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.Updates, hidden = false))
            advanceUntilIdle()

            assertNull(page.state.replacement)
            assertNull(page.state.capacity)
            assertEquals(NavLayout.BAR_CAPACITY, page.state.barSize)
            assertTrue(AppTab.Updates !in page.hiddenTabs())
            assertEquals(
                listOf(AppTab.Updates),
                page.state.rows
                    .filter { it.leftOut }
                    .map { it.tab },
            )
        }

    @Test
    fun `a page with pairs lists each bar tab with its partner and the tabs it can choose`() =
        runShellTest {
            val page = opened(Page(NavLayout(hidden = emptySet()), layers = true))

            assertEquals(page.state.barSize, page.state.pairRows.size)
            val first = page.state.pairRows.first()
            assertEquals(AppTab.Library, first.tab)
            assertEquals(AppTab.Upcoming, first.partner)
            assertEquals(listOf(AppTab.Updates, AppTab.Community, AppTab.Upcoming, AppTab.Stats), first.choices)
            assertNull(
                page.state.pairRows
                    .first { it.tab == AppTab.Search }
                    .partner,
            )
            assertEquals(
                AppTab.Updates,
                page.state.pairRows
                    .first { it.tab == AppTab.History }
                    .partner,
            )
        }

    @Test
    fun `a page with no tab past the bar lists no pairs`() =
        runShellTest {
            assertEquals(emptyList(), opened(Page(layers = true)).state.pairRows)
            assertEquals(emptyList(), opened(Page()).state.pairRows)
        }

    @Test
    fun `choosing a partner is stored and shown`() =
        runShellTest {
            val page = opened(Page(NavLayout(hidden = emptySet()), layers = true))

            page.send(NavigationSettingsEvent.SetPair(AppTab.Library, AppTab.Stats))
            advanceUntilIdle()

            assertEquals(
                AppTab.Stats,
                page.state.pairRows
                    .first { it.tab == AppTab.Library }
                    .partner,
            )
            assertEquals(
                AppTab.Upcoming,
                page.state.pairRows
                    .first { it.tab == AppTab.More }
                    .partner,
            )
            assertEquals(AppTab.Stats, page.layout.current.pairs[AppTab.Library])
        }

    @Test
    fun `choosing none leaves the tab without a partner`() =
        runShellTest {
            val page = opened(Page(NavLayout(hidden = emptySet()), layers = true))

            page.send(NavigationSettingsEvent.SetPair(AppTab.Library, null))
            advanceUntilIdle()

            assertNull(
                page.state.pairRows
                    .first { it.tab == AppTab.Library }
                    .partner,
            )
            assertEquals(
                AppTab.Upcoming,
                page.state.pairRows
                    .first { it.tab == AppTab.Search }
                    .partner,
            )
        }

    @Test
    fun `hiding a host hands its place to its partner and keeps every tab reachable`() =
        runShellTest {
            val page = opened(Page(NavLayout(hidden = emptySet()), layers = true))

            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.History, hidden = true))
            advanceUntilIdle()

            assertTrue(page.state.pairRows.none { it.tab == AppTab.History })
            assertTrue(page.state.pairRows.any { it.tab == AppTab.Updates })
            assertEquals(
                page.state.rows
                    .filter { it.leftOut }
                    .map { it.tab }
                    .toSet(),
                page.state.pairRows
                    .mapNotNull { it.partner }
                    .toSet(),
            )
        }

    @Test
    fun `choosing a partner on a page without pairs changes nothing`() =
        runShellTest {
            val page = opened(Page(NavLayout(hidden = emptySet())))

            page.send(NavigationSettingsEvent.SetPair(AppTab.Library, AppTab.Stats))
            advanceUntilIdle()

            assertEquals(emptyMap(), page.layout.current.pairs)
        }

    @Test
    fun `turning a tab on while the bar is full asks which tab to replace and changes nothing yet`() =
        runShellTest {
            val page = opened(Page())

            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.Updates, hidden = false))
            advanceUntilIdle()

            assertEquals(
                TabReplacement(AppTab.Updates, listOf(AppTab.Browse, AppTab.Search, AppTab.History)),
                page.state.replacement,
            )
            assertEquals(AppTab.OffByDefault, page.hiddenTabs())
            assertEquals(AppTab.Stock, page.layout.current.visibleTabs)
        }

    @Test
    fun `choosing the tab to replace trades the two places in one write`() =
        runShellTest {
            val page = opened(Page())
            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.Updates, hidden = false))
            advanceUntilIdle()

            page.send(NavigationSettingsEvent.ReplaceTab(tab = AppTab.Updates, replaced = AppTab.Search))
            advanceUntilIdle()

            assertNull(page.state.replacement)
            assertEquals(
                listOf(AppTab.Library, AppTab.Browse, AppTab.Updates, AppTab.History, AppTab.More),
                page.layout.current.visibleTabs,
            )
            assertEquals(5, page.state.shownCount)
            assertTrue(
                page.state.rows
                    .single { it.tab == AppTab.Search }
                    .hidden,
            )
        }

    @Test
    fun `backing out of the question changes nothing`() =
        runShellTest {
            val page = opened(Page())
            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.Updates, hidden = false))
            advanceUntilIdle()

            page.send(NavigationSettingsEvent.CancelReplacement)
            advanceUntilIdle()

            assertNull(page.state.replacement)
            assertEquals(AppTab.OffByDefault, page.hiddenTabs())
            assertFalse(page.state.isCustom)
        }

    @Test
    fun `anything else the reader does ends the question`() =
        runShellTest {
            val page = opened(Page())
            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.Updates, hidden = false))
            advanceUntilIdle()

            page.send(NavigationSettingsEvent.MoveTabDown(AppTab.Library))
            advanceUntilIdle()

            assertNull(page.state.replacement)
            assertEquals(AppTab.OffByDefault, page.hiddenTabs())
        }

    @Test
    fun `an answer for a tab that is no longer hidden changes nothing`() =
        runShellTest {
            val page = opened(Page())

            page.send(NavigationSettingsEvent.ReplaceTab(tab = AppTab.Browse, replaced = AppTab.History))
            page.send(NavigationSettingsEvent.ReplaceTab(tab = AppTab.Updates, replaced = AppTab.Library))
            advanceUntilIdle()

            assertEquals(AppTab.Stock, page.layout.current.visibleTabs)
            assertEquals(AppTab.OffByDefault, page.hiddenTabs())
        }

    @Test
    fun `an answer without a question changes nothing`() =
        runShellTest {
            val page = opened(Page())

            page.send(NavigationSettingsEvent.ReplaceTab(tab = AppTab.Updates, replaced = AppTab.History))
            advanceUntilIdle()

            assertEquals(AppTab.Stock, page.layout.current.visibleTabs)
            assertEquals(AppTab.OffByDefault, page.hiddenTabs())
        }

    @Test
    fun `an answer names only a tab the question offered`() =
        runShellTest {
            val page = opened(Page(NavLayout(hidden = setOf(AppTab.Stats))))
            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.Stats, hidden = false))
            advanceUntilIdle()
            val before = page.layout.current

            // Upcoming is shown but the bar leaves it out, and another tab than the one that was turned on is not the question's.
            page.send(NavigationSettingsEvent.ReplaceTab(tab = AppTab.Stats, replaced = AppTab.Upcoming))
            advanceUntilIdle()
            assertEquals(before, page.layout.current)
            assertNull(page.state.replacement, "a wrong answer still closes the question")

            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.Stats, hidden = false))
            advanceUntilIdle()
            page.send(NavigationSettingsEvent.ReplaceTab(tab = AppTab.Upcoming, replaced = AppTab.Search))
            advanceUntilIdle()
            assertEquals(before, page.layout.current)
        }

    @Test
    fun `turning a tab off leaves room so turning one on needs no question`() =
        runShellTest {
            val page = opened(Page())
            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.History, hidden = true))
            advanceUntilIdle()

            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.Updates, hidden = false))
            advanceUntilIdle()

            assertNull(page.state.replacement)
            assertEquals(5, page.state.shownCount)
            assertFalse(
                page.state.rows
                    .single { it.tab == AppTab.Updates }
                    .hidden,
            )
        }

    @Test
    fun `a docked page has no limit and turns a tab on with the plain switch`() =
        runShellTest {
            val page = opened(Page(docked = true))

            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.Updates, hidden = false))
            advanceUntilIdle()

            assertNull(page.state.capacity)
            assertNull(page.state.replacement)
            assertEquals(6, page.state.shownCount)
            assertEquals(6, page.layout.current.visibleTabs.size)
        }

    @Test
    fun `a layout made before the limit marks the tabs the bar leaves out and the next edit brings it within the bar`() =
        runShellTest {
            val page = opened(Page(NavLayout(hidden = emptySet())))

            assertEquals(9, page.state.shownCount)
            assertEquals(
                listOf(AppTab.Updates, AppTab.Upcoming, AppTab.Stats, AppTab.Community),
                page.state.rows
                    .filter { it.leftOut }
                    .map { it.tab },
            )

            page.send(NavigationSettingsEvent.SetHideBarOnScroll(true))
            advanceUntilIdle()

            assertEquals(5, page.state.shownCount)
            assertEquals(AppTab.OffByDefault, page.hiddenTabs())
            assertTrue(page.state.rows.none { it.leftOut })
        }

    @Test
    fun `an overfull layout offers only the tabs the bar draws and a replacement brings it within the bar`() =
        runShellTest {
            val page = opened(Page(NavLayout(hidden = setOf(AppTab.Stats))))

            page.send(NavigationSettingsEvent.SetTabHidden(AppTab.Stats, hidden = false))
            advanceUntilIdle()

            assertEquals(
                listOf(AppTab.Browse, AppTab.Search, AppTab.History),
                page.state.replacement
                    ?.candidates,
            )

            page.send(NavigationSettingsEvent.ReplaceTab(tab = AppTab.Stats, replaced = AppTab.Search))
            advanceUntilIdle()

            assertEquals(
                listOf(AppTab.Library, AppTab.Browse, AppTab.Stats, AppTab.History, AppTab.More),
                page.layout.current.visibleTabs,
            )
            assertEquals(5, page.state.shownCount)
        }
}
