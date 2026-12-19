package moe.boundless.data.testing

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.SidebarPreference
import moe.boundless.core.model.search.SearchMatchScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FakeNavigationPreferencesTest {
    @Test
    fun `the layout fake applies an update and publishes it`() =
        runTest {
            val layout = FakeNavLayoutPreferences()

            layout.update { it.withHidden(AppTab.Search, true) }

            assertEquals(listOf(AppTab.Library, AppTab.Browse, AppTab.History, AppTab.More), layout.layout.first().visibleTabs)
            assertTrue(layout.current.isHidden(AppTab.Search))
        }

    @Test
    fun `the sidebar fake keeps the preference and the hint apart`() =
        runTest {
            val sidebar = FakeSidebarPreferences()

            sidebar.setPreference(SidebarPreference.Hidden)
            assertEquals(SidebarPreference.Hidden, sidebar.preference.first())
            assertFalse(sidebar.summonLearned.first())

            sidebar.markSummonLearned()
            assertTrue(sidebar.summonLearned.first())
            assertEquals(SidebarPreference.Hidden, sidebar.current)
        }

    @Test
    fun `the search fakes follow the stored rules`() =
        runTest {
            val settings = FakeSearchPreferences()
            val history = FakeSearchHistory(listOf("Naruto", "naruto", " "))

            settings.update { it.copy(matchScope = SearchMatchScope.Title) }
            history.remember("bleach")

            assertEquals(SearchMatchScope.Title, settings.settings.first().matchScope)
            assertEquals(listOf("bleach", "Naruto"), history.recent.first())

            history.remove("bleach")
            assertEquals(listOf("Naruto"), history.current)

            history.clear()
            assertEquals(emptyList(), history.current)
        }
}
