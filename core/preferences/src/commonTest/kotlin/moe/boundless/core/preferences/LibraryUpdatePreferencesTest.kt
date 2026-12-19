package moe.boundless.core.preferences

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.library.LibraryUpdateSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The stored Library Updates choices: the Flutter store's defaults, the offered intervals and the fallbacks, over the real keys. */
class LibraryUpdatePreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: LibraryUpdatePreferences = DataStoreLibraryUpdatePreferences(store)

    // Every field away from its default, so a field that is not stored shows as a difference.
    private val changed =
        LibraryUpdateSettings(
            autoCheckEnabled = true,
            checkIntervalHours = 3,
            notifyOnNewChapters = false,
            perTitleNotifications = true,
            hideNotificationContent = true,
            skipCompletedTitles = true,
            skipUnreadTitles = true,
            wifiOnly = true,
            unmeteredOnly = true,
            smartSkip = true,
            excludeUncategorized = true,
        )

    private suspend fun settings(): LibraryUpdateSettings = preferences.settings.first()

    private suspend fun storedKeys(): Set<String> =
        store.data
            .first()
            .asMap()
            .keys
            .map { it.name }
            .toSet()

    @Test
    fun `a fresh install has the default settings`() =
        runTest {
            val fresh = settings()

            assertEquals(LibraryUpdateSettings(), fresh)
            assertFalse(fresh.autoCheckEnabled)
            assertEquals(12, fresh.checkIntervalHours)
            assertTrue(fresh.notifyOnNewChapters)
            assertFalse(fresh.perTitleNotifications)
            assertFalse(fresh.hideNotificationContent)
            assertFalse(fresh.skipCompletedTitles)
            assertFalse(fresh.skipUnreadTitles)
            assertFalse(fresh.wifiOnly)
            assertFalse(fresh.unmeteredOnly)
            assertFalse(fresh.smartSkip)
            assertFalse(fresh.excludeUncategorized)
        }

    @Test
    fun `the test value differs from the default in every field`() {
        val defaults = LibraryUpdateSettings()

        assertNotEquals(defaults.autoCheckEnabled, changed.autoCheckEnabled)
        assertNotEquals(defaults.checkIntervalHours, changed.checkIntervalHours)
        assertNotEquals(defaults.notifyOnNewChapters, changed.notifyOnNewChapters)
        assertNotEquals(defaults.perTitleNotifications, changed.perTitleNotifications)
        assertNotEquals(defaults.hideNotificationContent, changed.hideNotificationContent)
        assertNotEquals(defaults.skipCompletedTitles, changed.skipCompletedTitles)
        assertNotEquals(defaults.skipUnreadTitles, changed.skipUnreadTitles)
        assertNotEquals(defaults.wifiOnly, changed.wifiOnly)
        assertNotEquals(defaults.unmeteredOnly, changed.unmeteredOnly)
        assertNotEquals(defaults.smartSkip, changed.smartSkip)
        assertNotEquals(defaults.excludeUncategorized, changed.excludeUncategorized)
    }

    @Test
    fun `every field round trips`() =
        runTest {
            preferences.update { changed }

            assertEquals(changed, settings())
        }

    @Test
    fun `every offered interval round trips`() =
        runTest {
            listOf(1, 3, 6, 12, 24).forEach { hours ->
                preferences.update { it.copy(checkIntervalHours = hours) }
                assertEquals(hours, settings().checkIntervalHours)
            }
        }

    @Test
    fun `an interval out of range reads twelve`() =
        runTest {
            listOf(0, -3, 2, 7, 13, 25, 48, 168, Int.MAX_VALUE, Int.MIN_VALUE).forEach { hours ->
                store.edit { it[intPreferencesKey("update_interval_hours")] = hours }

                assertEquals(12, settings().checkIntervalHours, "stored $hours")
            }
        }

    @Test
    fun `an interval of the wrong type reads twelve`() =
        runTest {
            store.edit { it[stringPreferencesKey("update_interval_hours")] = "6" }
            assertEquals(12, settings().checkIntervalHours)

            store.edit { it[longPreferencesKey("update_interval_hours")] = 6L }
            assertEquals(12, settings().checkIntervalHours)
        }

    @Test
    fun `an interval that is not offered is not stored by an update`() =
        runTest {
            preferences.update { it.copy(checkIntervalHours = 7) }

            assertTrue(storedKeys().isEmpty())
            assertEquals(12, settings().checkIntervalHours)
        }

    @Test
    fun `an interval that is not offered replaces a stored one with twelve`() =
        runTest {
            preferences.update { it.copy(checkIntervalHours = 6) }

            preferences.update { it.copy(checkIntervalHours = 7) }

            assertEquals(12, settings().checkIntervalHours)
        }

    @Test
    fun `settings are stored under the update keys`() =
        runTest {
            preferences.update { changed }

            val raw = store.data.first()

            assertEquals(true, raw[booleanPreferencesKey("update_auto_check")])
            assertEquals(3, raw[intPreferencesKey("update_interval_hours")])
            assertEquals(false, raw[booleanPreferencesKey("update_notify")])
            assertEquals(true, raw[booleanPreferencesKey("update_per_title")])
            assertEquals(true, raw[booleanPreferencesKey("update_hide_content")])
            assertEquals(true, raw[booleanPreferencesKey("update_skip_completed")])
            assertEquals(true, raw[booleanPreferencesKey("update_skip_unread")])
            assertEquals(true, raw[booleanPreferencesKey("update_wifi_only")])
            assertEquals(true, raw[booleanPreferencesKey("update_unmetered_only")])
            assertEquals(true, raw[booleanPreferencesKey("update_smart_skip")])
            assertEquals(true, raw[booleanPreferencesKey("update_exclude_uncategorized")])
        }

    @Test
    fun `a value of the wrong type reads as the default`() =
        runTest {
            store.edit {
                it[stringPreferencesKey("update_auto_check")] = "yes"
                it[intPreferencesKey("update_notify")] = 0
                it[stringPreferencesKey("update_wifi_only")] = "true"
            }

            assertEquals(LibraryUpdateSettings(), settings())
        }

    @Test
    fun `a file with only other keys loads the defaults`() =
        runTest {
            store.edit { it[stringPreferencesKey("last_repo_url")] = "https://example.com/repo" }

            assertEquals(LibraryUpdateSettings(), settings())
        }

    @Test
    fun `update changes only the fields it names and keeps the others`() =
        runTest {
            preferences.update { changed }

            preferences.update { it.copy(wifiOnly = false) }

            assertEquals(changed.copy(wifiOnly = false), settings())
        }

    @Test
    fun `update writes only the keys of the fields that changed`() =
        runTest {
            preferences.update { it.copy(autoCheckEnabled = true, checkIntervalHours = 24) }

            assertEquals(setOf("update_auto_check", "update_interval_hours"), storedKeys())
        }

    @Test
    fun `update that changes nothing writes nothing`() =
        runTest {
            preferences.update { it }
            preferences.update { it.copy(notifyOnNewChapters = true, checkIntervalHours = 12) }

            assertTrue(storedKeys().isEmpty())
        }

    @Test
    fun `two writers of different fields do not lose each other's keys`() =
        runTest {
            val first = launch { repeat(WRITES) { index -> preferences.update { it.copy(wifiOnly = index % 2 == 0) } } }
            val second =
                launch { repeat(WRITES) { index -> preferences.update { it.copy(checkIntervalHours = listOf(1, 3, 6)[index % 3]) } } }
            first.join()
            second.join()

            val saved = settings()

            assertTrue(saved.wifiOnly)
            assertEquals(6, saved.checkIntervalHours)
        }

    @Test
    fun `observers see each change`() =
        runTest {
            preferences.settings.test {
                assertEquals(LibraryUpdateSettings(), awaitItem())
                preferences.update { it.copy(autoCheckEnabled = true) }
                assertTrue(awaitItem().autoCheckEnabled)
                preferences.update { it.copy(checkIntervalHours = 1) }
                assertEquals(1, awaitItem().checkIntervalHours)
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
                DataStoreHistoryPreferences(store).update { it.copy(groupByDate = false) }
                preferences.update { it.copy(smartSkip = true) }
                assertTrue(awaitItem().smartSkip)
                expectNoEvents()
            }
        }

    @Test
    fun `a change between two intervals that are not offered wakes nobody`() =
        runTest {
            store.edit { it[intPreferencesKey("update_interval_hours")] = 7 }

            preferences.settings.test {
                assertEquals(12, awaitItem().checkIntervalHours)
                store.edit { it[intPreferencesKey("update_interval_hours")] = 9 }
                expectNoEvents()
            }
        }

    private companion object {
        const val WRITES = 51
    }
}
