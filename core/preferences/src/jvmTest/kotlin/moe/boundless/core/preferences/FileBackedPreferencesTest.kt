package moe.boundless.core.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The real DataStore file: the flag survives the store being closed and opened again, as it does across a launch. */
class FileBackedPreferencesTest {
    private val file = Files.createTempDirectory("boundless-prefs-test").resolve("app.preferences_pb")
    private val scopes = mutableListOf<CoroutineScope>()

    /** DataStore allows one live store per file, so a restart ends the earlier store's scope first. */
    private fun open(): AppPreferences {
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob()).also { scopes += it }
        return DataStoreAppPreferences(PreferenceDataStoreFactory.createWithPath(scope = scope, produceFile = { file.toString().toPath() }))
    }

    private fun close() {
        // DataStore frees the file once the earlier scope has finished, not when it is only cancelled.
        runBlocking { scopes.forEach { it.coroutineContext.job.cancelAndJoin() } }
        scopes.clear()
    }

    @AfterTest
    fun cleanUp() {
        close()
        Files.deleteIfExists(file)
        Files.deleteIfExists(file.parent)
    }

    @Test
    fun `a fresh file updates sources on launch`() =
        runTest {
            assertEquals(true, open().autoUpdateSourcesOnLaunch.first())
        }

    @Test
    fun `the flag survives a restart`() =
        runTest {
            open().setAutoUpdateSourcesOnLaunch(false)
            close()

            assertEquals(false, open().autoUpdateSourcesOnLaunch.first())
        }

    @Test
    fun `the last repository and the flag are kept together`() =
        runTest {
            val first = open()
            first.setLastRepoUrl("https://example.com/repo")
            first.setAutoUpdateSourcesOnLaunch(false)
            close()

            val second = open()
            assertEquals("https://example.com/repo", second.lastRepoUrl.first())
            assertEquals(false, second.autoUpdateSourcesOnLaunch.first())
        }
}
