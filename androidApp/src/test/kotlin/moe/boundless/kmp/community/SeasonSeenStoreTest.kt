package moe.boundless.kmp.community

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SeasonSeenStoreTest {
    private val folder = File.createTempFile("season", "dir").apply { delete() }.also { it.mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun open(): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope, produceFile = {
            File(folder, "prefs.preferences_pb")
        })

    @AfterTest
    fun cleanUp() {
        scope.cancel()
        folder.deleteRecursively()
    }

    @Test
    fun `nothing is seen before the first mark`() =
        runBlocking {
            assertNull(DataStoreSeasonSeenStore(open()).lastSeen())
        }

    @Test
    fun `a marked season is read back and a later one replaces it`() =
        runBlocking {
            val store = DataStoreSeasonSeenStore(open())

            store.markSeen("2026-10")
            assertEquals("2026-10", store.lastSeen())

            store.markSeen("2026-11")
            assertEquals("2026-11", store.lastSeen())
        }
}
