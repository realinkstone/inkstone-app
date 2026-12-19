package moe.boundless.core.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentSettings
import okio.Path.Companion.toPath
import org.koin.dsl.koinApplication
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The real DataStore file: the content and chapter choices survive the store being closed and opened again, as across a launch. */
class FileBackedContentPreferencesTest {
    private val file = Files.createTempDirectory("boundless-content-prefs-test").resolve("app.preferences_pb")
    private val scopes = mutableListOf<CoroutineScope>()

    /** DataStore allows one live store per file, so a restart ends the earlier store's scope first. */
    private fun openStore() =
        CoroutineScope(Dispatchers.Default + SupervisorJob()).also { scopes += it }.let { scope ->
            PreferenceDataStoreFactory.createWithPath(scope = scope, produceFile = { file.toString().toPath() })
        }

    private suspend fun close() {
        scopes.forEach { it.coroutineContext[Job]?.cancelAndJoin() }
        scopes.clear()
    }

    @AfterTest
    fun cleanUp() {
        runBlocking { close() }
        Files.deleteIfExists(file)
        Files.deleteIfExists(file.parent)
    }

    @Test
    fun `a fresh file has the default content settings`() =
        runTest {
            assertEquals(ContentSettings(), DataStoreContentPreferences(openStore()).settings.first())
        }

    @Test
    fun `the content choices survive a restart`() =
        runTest {
            val first = DataStoreContentPreferences(openStore())
            first.setAction(ContentRating.Mature, ContentAction.Show)
            first.setAction(ContentRating.Unknown, ContentAction.Hide)
            first.setShowAdultSources(true)
            first.setUnrestrictedUnlocked(true)
            close()

            val saved = DataStoreContentPreferences(openStore()).settings.first()

            assertEquals(ContentAction.Hide, saved.unknownAction)
            assertEquals(ContentAction.Show, saved.matureAction)
            assertEquals(ContentAction.Hide, saved.restrictedAction)
            assertTrue(saved.showAdultSources)
            assertTrue(saved.unrestrictedUnlocked)
        }

    @Test
    fun `the unlock can be taken back and stays taken back after a restart`() =
        runTest {
            val first = DataStoreContentPreferences(openStore())
            first.setUnrestrictedUnlocked(true)
            first.setUnrestrictedUnlocked(false)
            close()

            assertEquals(false, DataStoreContentPreferences(openStore()).settings.first().unrestrictedUnlocked)
        }

    @Test
    fun `the chapter list choices survive a restart`() =
        runTest {
            val first = DataStoreChapterListPreferences(openStore())
            first.setHideRead(true)
            first.setMergeDuplicates(true)
            first.setNewestFirst(false)
            close()

            val saved = DataStoreChapterListPreferences(openStore()).settings.first()

            assertEquals(ChapterListSettings(hideRead = true, mergeDuplicates = true, newestFirst = false), saved)
        }

    @Test
    fun `all three stores share one file without disturbing each other`() =
        runTest {
            val store = openStore()
            DataStoreAppPreferences(store).setLastRepoUrl("https://example.com/repo")
            DataStoreContentPreferences(store).setShowAdultSources(true)
            DataStoreChapterListPreferences(store).setHideRead(true)
            close()

            val reopened = openStore()
            assertEquals("https://example.com/repo", DataStoreAppPreferences(reopened).lastRepoUrl.first())
            assertTrue(DataStoreContentPreferences(reopened).settings.first().showAdultSources)
            assertTrue(DataStoreChapterListPreferences(reopened).settings.first().hideRead)
        }

    @Test
    fun `the preferences module binds both stores`() {
        val app = koinApplication { modules(preferencesModule) }
        try {
            assertIs<DataStoreContentPreferences>(app.koin.get<ContentPreferences>())
            assertIs<DataStoreChapterListPreferences>(app.koin.get<ChapterListPreferences>())
        } finally {
            app.close()
        }
    }
}
