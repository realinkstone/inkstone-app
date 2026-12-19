package moe.boundless.core.preferences

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.library.HistorySettings
import moe.boundless.core.model.library.HistorySortOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The stored History tab choices: the Flutter `HistoryPreferencesStore` defaults and fallbacks over the real DataStore keys. */
class HistoryPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: HistoryPreferences = DataStoreHistoryPreferences(store)

    private suspend fun settings(): HistorySettings = preferences.settings.first()

    private suspend fun storedKeys(): Set<String> =
        store.data
            .first()
            .asMap()
            .keys
            .map { it.name }
            .toSet()

    @Test
    fun `defaults match the History tab before the store existed`() =
        runTest {
            val fresh = settings()

            assertEquals(HistorySettings(), fresh)
            assertEquals(HistorySortOrder.LastRead, fresh.sortOrder)
            assertTrue(fresh.groupByDate)
        }

    @Test
    fun `a file without the keys loads the defaults`() =
        runTest {
            preferences.update { it.copy(sortOrder = HistorySortOrder.Progress) }
            store.edit { it.remove(stringPreferencesKey("history_sort_order")) }
            store.edit { it[stringPreferencesKey("unrelated")] = "1" }

            assertEquals(HistorySettings(), settings())
        }

    @Test
    fun `wrong types and an unknown order name fall back`() =
        runTest {
            store.edit {
                it[stringPreferencesKey("history_sort_order")] = "mostTimeRead"
                it[stringPreferencesKey("history_group_by_date")] = "no"
            }

            assertEquals(HistorySettings(), settings())
        }

    @Test
    fun `a number where the order should be falls back`() =
        runTest {
            store.edit {
                it[intPreferencesKey("history_sort_order")] = 3
                it[intPreferencesKey("history_group_by_date")] = 0
            }

            assertEquals(HistorySettings(), settings())
        }

    @Test
    fun `an order name in the wrong case is unknown`() =
        runTest {
            store.edit { it[stringPreferencesKey("history_sort_order")] = "oldestRead" }

            assertEquals(HistorySortOrder.LastRead, settings().sortOrder)
        }

    @Test
    fun `every field round trips`() =
        runTest {
            preferences.update { it.copy(sortOrder = HistorySortOrder.TitleDescending, groupByDate = false) }

            assertEquals(HistorySettings(HistorySortOrder.TitleDescending, groupByDate = false), settings())
        }

    @Test
    fun `every order round trips`() =
        runTest {
            HistorySortOrder.entries.forEach { order ->
                preferences.update { it.copy(sortOrder = order) }
                assertEquals(order, settings().sortOrder)
            }
        }

    @Test
    fun `the order is stored by name and the grouping as a switch`() =
        runTest {
            preferences.update { it.copy(sortOrder = HistorySortOrder.OldestRead, groupByDate = false) }

            val raw = store.data.first()

            assertEquals("OldestRead", raw[stringPreferencesKey("history_sort_order")])
            assertEquals(false, raw[booleanPreferencesKey("history_group_by_date")])
        }

    @Test
    fun `update changes only the field it names`() =
        runTest {
            preferences.update { it.copy(sortOrder = HistorySortOrder.TitleAscending, groupByDate = false) }

            preferences.update { it.copy(groupByDate = true) }

            assertEquals(HistorySettings(HistorySortOrder.TitleAscending, groupByDate = true), settings())
        }

    @Test
    fun `update writes only the keys of the fields that changed`() =
        runTest {
            preferences.update { it.copy(groupByDate = false) }

            assertEquals(setOf("history_group_by_date"), storedKeys())
        }

    @Test
    fun `update that changes nothing writes nothing`() =
        runTest {
            preferences.update { it }

            assertTrue(storedKeys().isEmpty())
        }

    @Test
    fun `two writers of different fields do not lose each other's keys`() =
        runTest {
            val first = launch { repeat(WRITES) { index -> preferences.update { it.copy(groupByDate = index % 2 == 1) } } }
            val second =
                launch { repeat(WRITES) { index -> preferences.update { it.copy(sortOrder = HistorySortOrder.entries[(index + 1) % 5]) } } }
            first.join()
            second.join()

            val saved = settings()

            assertFalse(saved.groupByDate)
            assertEquals(HistorySortOrder.OldestRead, saved.sortOrder)
        }

    @Test
    fun `a change notifies and a repeat does not`() =
        runTest {
            preferences.settings.test {
                assertEquals(HistorySettings(), awaitItem())
                preferences.update { it.copy(sortOrder = HistorySortOrder.Progress) }
                assertEquals(HistorySortOrder.Progress, awaitItem().sortOrder)
                preferences.update { it.copy(sortOrder = HistorySortOrder.Progress) }
                preferences.update { it.copy(groupByDate = false) }
                assertFalse(awaitItem().groupByDate)
                expectNoEvents()
            }
        }

    @Test
    fun `a write of an unrelated key does not wake observers`() =
        runTest {
            val app: AppPreferences = DataStoreAppPreferences(store)

            preferences.settings.test {
                awaitItem()
                app.setLastRepoUrl("https://example.com/repo")
                DataStoreLibraryPreferences(store).update { it.copy(showAllTab = false) }
                preferences.update { it.copy(groupByDate = false) }
                assertFalse(awaitItem().groupByDate)
                expectNoEvents()
            }
        }

    private companion object {
        const val WRITES = 51
    }
}
