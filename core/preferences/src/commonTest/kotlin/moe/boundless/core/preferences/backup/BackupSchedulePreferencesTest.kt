package moe.boundless.core.preferences.backup

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.backup.BackupScheduleSettings
import moe.boundless.core.preferences.MemoryPreferencesStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Automatic Backup settings against the cases of the Dart `BackupScheduleStore` tests. */
class BackupSchedulePreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: BackupSchedulePreferences = DataStoreBackupSchedulePreferences(store)

    private suspend fun settings() = preferences.settings.first()

    @Test
    fun `a fresh install has the Dart defaults`() =
        runTest {
            val fresh = settings()

            assertEquals(false, fresh.enabled)
            assertEquals(24, fresh.intervalHours)
            assertEquals(5, fresh.keepCount)
            assertEquals(true, fresh.safetySnapshot)
            assertNull(fresh.lastAtEpochMillis)
            assertEquals(BackupScheduleSettings(), fresh)
        }

    @Test
    fun `settings stored before the safety snapshot existed load it as on`() =
        runTest {
            preferences.update { it.copy(enabled = true, intervalHours = 72, keepCount = 10, lastAtEpochMillis = 1_700_000_000_000) }

            val loaded = settings()
            assertEquals(true, loaded.safetySnapshot)
            assertEquals(true, loaded.enabled)
            assertEquals(72, loaded.intervalHours)
            assertEquals(10, loaded.keepCount)
            assertEquals(1_700_000_000_000, loaded.lastAtEpochMillis)
        }

    @Test
    fun `the new interval and keep choices round trip as plain numbers`() =
        runTest {
            preferences.update { it.copy(intervalHours = 720, keepCount = 0, safetySnapshot = false) }

            val loaded = DataStoreBackupSchedulePreferences(store).settings.first()
            assertEquals(720, loaded.intervalHours)
            assertEquals(0, loaded.keepCount)
            assertEquals(false, loaded.safetySnapshot)
        }

    @Test
    fun `a value the page does not offer stays selectable`() =
        runTest {
            preferences.update { it.copy(intervalHours = 8, keepCount = 7) }

            val loaded = settings()
            assertEquals(8, loaded.intervalHours)
            assertEquals(7, loaded.keepCount)
            assertTrue(8 in loaded.intervalChoices())
            assertTrue(7 in loaded.keepChoices())
        }

    @Test
    fun `an interval below an hour reads as the default and a negative count as unlimited`() =
        runTest {
            preferences.update { it.copy(intervalHours = 0, keepCount = -3) }

            val loaded = settings()
            assertEquals(24, loaded.intervalHours)
            assertEquals(0, loaded.keepCount)
        }

    @Test
    fun `the last run can be recorded and cleared`() =
        runTest {
            preferences.update { it.copy(lastAtEpochMillis = 123) }
            assertEquals(123, settings().lastAtEpochMillis)

            preferences.update { it.copy(lastAtEpochMillis = null) }
            assertNull(settings().lastAtEpochMillis)
        }

    @Test
    fun `a value of the wrong type reads as the default`() =
        runTest {
            store.edit { it[stringPreferencesKey("backup_auto_enabled")] = "yes" }
            store.edit { it[stringPreferencesKey("backup_auto_interval_hours")] = "soon" }

            assertEquals(BackupScheduleSettings(), settings())
        }

    @Test
    fun `an unrelated write does not wake the schedule`() =
        runTest {
            preferences.settings.test {
                assertEquals(BackupScheduleSettings(), awaitItem())

                store.edit { it[stringPreferencesKey("something_else")] = "x" }
                preferences.update { it.copy(enabled = true) }

                assertEquals(true, awaitItem().enabled)
                cancelAndIgnoreRemainingEvents()
            }
        }
}
