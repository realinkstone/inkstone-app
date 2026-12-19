package moe.boundless.core.preferences

import androidx.datastore.preferences.core.booleanPreferencesKey
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What a series page's chapter list remembers: hide read and merge duplicates off, newest first on. */
class ChapterListPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: ChapterListPreferences = DataStoreChapterListPreferences(store)

    private suspend fun settings(): ChapterListSettings = preferences.settings.first()

    @Test
    fun `a fresh install hides nothing and lists the newest chapter first`() =
        runTest {
            val fresh = settings()

            assertEquals(ChapterListSettings(), fresh)
            assertFalse(fresh.hideRead)
            assertFalse(fresh.mergeDuplicates)
            assertTrue(fresh.newestFirst)
        }

    @Test
    fun `hide read round trips`() =
        runTest {
            preferences.setHideRead(true)
            assertTrue(settings().hideRead)

            preferences.setHideRead(false)
            assertFalse(settings().hideRead)
        }

    @Test
    fun `merge duplicates round trips`() =
        runTest {
            preferences.setMergeDuplicates(true)
            assertTrue(settings().mergeDuplicates)

            preferences.setMergeDuplicates(false)
            assertFalse(settings().mergeDuplicates)
        }

    @Test
    fun `newest first can be turned off and on again`() =
        runTest {
            preferences.setNewestFirst(false)
            assertFalse(settings().newestFirst)

            preferences.setNewestFirst(true)
            assertTrue(settings().newestFirst)
        }

    @Test
    fun `each setting leaves the others alone`() =
        runTest {
            preferences.setNewestFirst(false)
            preferences.setHideRead(true)

            val saved = settings()

            assertTrue(saved.hideRead)
            assertFalse(saved.mergeDuplicates)
            assertFalse(saved.newestFirst)
        }

    @Test
    fun `the settings are stored under the chapter keys`() =
        runTest {
            preferences.setHideRead(true)
            preferences.setMergeDuplicates(true)
            preferences.setNewestFirst(false)

            val raw = store.data.first()

            assertEquals(true, raw[booleanPreferencesKey("chapter_hide_read")])
            assertEquals(true, raw[booleanPreferencesKey("chapter_merge_duplicates")])
            assertEquals(false, raw[booleanPreferencesKey("chapter_newest_first")])
        }

    @Test
    fun `observers see each change`() =
        runTest {
            preferences.settings.test {
                assertEquals(ChapterListSettings(), awaitItem())
                preferences.setHideRead(true)
                assertTrue(awaitItem().hideRead)
                preferences.setNewestFirst(false)
                assertFalse(awaitItem().newestFirst)
            }
        }

    @Test
    fun `an unrelated preference does not wake observers`() =
        runTest {
            val app: AppPreferences = DataStoreAppPreferences(store)

            preferences.settings.test {
                awaitItem()
                app.setLastRepoUrl("https://example.com/repo")
                preferences.setMergeDuplicates(true)
                assertTrue(awaitItem().mergeDuplicates)
                expectNoEvents()
            }
        }

    @Test
    fun `the chapter settings leave the content settings alone`() =
        runTest {
            val content: ContentPreferences = DataStoreContentPreferences(store)
            content.setShowAdultSources(true)

            preferences.setHideRead(true)

            assertTrue(content.settings.first().showAdultSources)
        }
}
