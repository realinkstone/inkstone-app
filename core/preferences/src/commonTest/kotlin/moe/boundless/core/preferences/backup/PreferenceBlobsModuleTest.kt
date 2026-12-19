package moe.boundless.core.preferences.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.HistorySettings
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.preferences.HistoryPreferences
import moe.boundless.core.preferences.MemoryPreferencesStore
import moe.boundless.core.preferences.preferencesModule
import moe.boundless.core.preferences.reader.ReaderPreferences
import moe.boundless.core.preferences.reader.readerPreferencesModule
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

/** The backup side of `preferencesModule`: it resolves over one DataStore, with or without the reader module listed beside it. */
class PreferenceBlobsModuleTest {
    private fun app(
        store: MemoryPreferencesStore,
        vararg more: Module,
    ) = koinApplication {
        allowOverride(true)
        modules(listOf(preferencesModule) + more + module { single<DataStore<Preferences>> { store } })
    }

    @Test
    fun `the preferences module binds the adapters the retained blobs and the schedule`() {
        val app = app(MemoryPreferencesStore())

        assertEquals(
            22,
            app.koin
                .get<PreferenceBlobs>()
                .all()
                .size,
        )
        assertIs<StoredRetainedBlobs>(app.koin.get<RetainedBlobs>())
        assertIs<DataStoreBackupSchedulePreferences>(app.koin.get<BackupSchedulePreferences>())
        app.close()
    }

    @Test
    fun `each binding is one instance`() {
        val app = app(MemoryPreferencesStore())

        assertSame(app.koin.get<PreferenceBlobs>(), app.koin.get<PreferenceBlobs>())
        assertSame(app.koin.get<RetainedBlobs>(), app.koin.get<RetainedBlobs>())
        app.close()
    }

    @Test
    fun `listing the reader module beside it is harmless`() {
        val app = app(MemoryPreferencesStore(), readerPreferencesModule)

        assertEquals(
            22,
            app.koin
                .get<PreferenceBlobs>()
                .all()
                .size,
        )
        assertIs<ReaderPreferences>(app.koin.get<ReaderPreferences>())
        app.close()
    }

    @Test
    fun `a blob written through the module reaches the store the app reads`() =
        runTest {
            val app = app(MemoryPreferencesStore())

            val history = app.koin.get<PreferenceBlobs>().blobFor("history_preferences_store_v1")
            val result = history?.write(parse("""{"sortOrder":"progress","groupByDate":false}"""))

            assertIs<Outcome.Success<Unit>>(result)
            val stored =
                app.koin
                    .get<HistoryPreferences>()
                    .settings
                    .first()
            assertEquals(HistorySettings(HistorySortOrder.Progress, groupByDate = false), stored)
            app.close()
        }

    @Test
    fun `a PIN the lock slice binds is the one the retained blobs ask`() =
        runTest {
            val app = app(MemoryPreferencesStore(), module { single<DevicePin> { DevicePin { true } } })

            app.koin.get<RetainedBlobs>().put("app_lock_store_v1", parse("""{"isEnabled":true}"""))

            assertEquals(parse("""{"isEnabled":true}"""), app.koin.get<RetainedBlobs>().get("app_lock_store_v1"))
            app.close()
        }

    @Test
    fun `with no PIN bound a lock blob goes in off`() =
        runTest {
            val app = app(MemoryPreferencesStore())

            app.koin.get<RetainedBlobs>().put("app_lock_store_v1", parse("""{"isEnabled":true}"""))

            assertEquals(parse("""{"isEnabled":false}"""), app.koin.get<RetainedBlobs>().get("app_lock_store_v1"))
            app.close()
        }
}
