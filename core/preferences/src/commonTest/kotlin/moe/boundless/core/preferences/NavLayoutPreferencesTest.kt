package moe.boundless.core.preferences

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The stored tab layout: the Flutter `NavLayoutStore` rules over the real DataStore keys. */
class NavLayoutPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: NavLayoutPreferences = DataStoreNavLayoutPreferences(store)

    private suspend fun layout(): NavLayout = preferences.layout.first()

    private val extras = listOf(AppTab.Updates, AppTab.Upcoming, AppTab.Stats, AppTab.Community)

    @Test
    fun `a fresh install shows the five tabs in the stock order with every switch off`() =
        runTest {
            val fresh = layout()

            assertEquals(NavLayout(), fresh)
            assertEquals(AppTab.Stock, fresh.visibleTabs)
            assertFalse(fresh.hideBarOnScroll)
            assertFalse(fresh.continueButton)
            assertFalse(fresh.confirmExit)
        }

    @Test
    fun `a new order is remembered`() =
        runTest {
            preferences.update { it.withOrder(listOf(AppTab.History, AppTab.Library, AppTab.More, AppTab.Browse, AppTab.Search)) }

            assertEquals(listOf(AppTab.History, AppTab.Library, AppTab.More, AppTab.Browse, AppTab.Search), layout().visibleTabs)
        }

    @Test
    fun `a move is remembered`() =
        runTest {
            preferences.update { it.moved(oldIndex = 0, newIndex = 2) }

            assertEquals(listOf(AppTab.Browse, AppTab.Search, AppTab.Library, AppTab.History) + extras + AppTab.More, layout().tabOrder)
        }

    @Test
    fun `a hidden tab is remembered and shown again`() =
        runTest {
            preferences.update { it.withHidden(AppTab.Search, true).withHidden(AppTab.History, true) }
            assertEquals(listOf(AppTab.Library, AppTab.Browse, AppTab.More), layout().visibleTabs)

            preferences.update { it.withHidden(AppTab.Search, false) }
            assertEquals(listOf(AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.More), layout().visibleTabs)
        }

    @Test
    fun `Library and More cannot be hidden`() =
        runTest {
            preferences.update { it.withHidden(AppTab.Library, true).withHidden(AppTab.More, true) }

            assertEquals(AppTab.Stock, layout().visibleTabs)
        }

    @Test
    fun `each switch is remembered and leaves the tabs alone`() =
        runTest {
            preferences.update { it.moved(0, 3) }
            preferences.update { it.copy(hideBarOnScroll = true) }
            preferences.update { it.copy(continueButton = true) }
            preferences.update { it.copy(confirmExit = true) }

            val saved = layout()

            assertTrue(saved.hideBarOnScroll)
            assertTrue(saved.continueButton)
            assertTrue(saved.confirmExit)
            assertEquals(listOf(AppTab.Browse, AppTab.Search, AppTab.History, AppTab.Library) + extras + AppTab.More, saved.tabOrder)
        }

    @Test
    fun `a double tap pair is remembered and cleared`() =
        runTest {
            preferences.update { it.withHidden(AppTab.Stats, false).withPair(AppTab.Search, AppTab.Stats) }

            assertEquals(mapOf(AppTab.Search to AppTab.Stats), layout().pairs)

            preferences.update { it.withPair(AppTab.Search, null) }

            assertEquals(emptyMap(), layout().pairs)
        }

    @Test
    fun `restoring the tabs keeps the switches`() =
        runTest {
            preferences.update { it.moved(0, 3).withHidden(AppTab.Browse, true).copy(confirmExit = true) }
            preferences.update { it.withTabsRestored() }

            val saved = layout()

            assertEquals(AppTab.Stock, saved.visibleTabs)
            assertFalse(saved.isCustom)
            assertTrue(saved.confirmExit)
        }

    @Test
    fun `two writers do not lose each others fields`() =
        runTest {
            preferences.update { it.moved(0, 1) }
            preferences.update { it.withHidden(AppTab.History, true) }
            preferences.update { it.copy(continueButton = true) }

            val saved = layout()

            assertEquals(listOf(AppTab.Browse, AppTab.Library, AppTab.Search, AppTab.More), saved.visibleTabs)
            assertTrue(saved.continueButton)
        }

    @Test
    fun `damaged stored text reads as a repaired layout`() =
        runTest {
            store.edit {
                it[stringPreferencesKey("nav_tab_order")] = "history,nonsense,history,,library"
                it[stringPreferencesKey("nav_hidden_tabs")] = "library,search,settings,nonsense"
            }

            val read = layout()

            assertEquals(listOf(AppTab.History, AppTab.Library, AppTab.Browse, AppTab.Search) + extras + AppTab.More, read.tabOrder)
            assertEquals(listOf(AppTab.History, AppTab.Library, AppTab.Browse, AppTab.More), read.visibleTabs)
        }

    @Test
    fun `an empty stored order reads as the stock order`() =
        runTest {
            store.edit {
                it[stringPreferencesKey("nav_tab_order")] = ""
                it[booleanPreferencesKey("nav_confirm_exit")] = true
            }

            val read = layout()

            assertEquals(AppTab.Default, read.tabOrder)
            assertTrue(read.confirmExit)
        }

    @Test
    fun `an update that changes nothing writes nothing`() =
        runTest {
            preferences.update { it }

            assertEquals(null, store.data.first()[stringPreferencesKey("nav_tab_order")])
        }

    @Test
    fun `the layout flow stays quiet for a write of an unrelated key`() =
        runTest {
            preferences.layout.test {
                assertEquals(NavLayout(), awaitItem())

                store.edit { it[stringPreferencesKey("something_else")] = "x" }
                expectNoEvents()

                preferences.update { it.copy(continueButton = true) }
                assertTrue(awaitItem().continueButton)
            }
        }
}
