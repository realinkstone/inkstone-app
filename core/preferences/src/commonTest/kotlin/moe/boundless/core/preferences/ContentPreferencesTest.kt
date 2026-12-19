package moe.boundless.core.preferences

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The stored content choices: the Flutter store's defaults and round trips, over the real DataStore keys. */
class ContentPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: ContentPreferences = DataStoreContentPreferences(store)

    private suspend fun settings(): ContentSettings = preferences.settings.first()

    @Test
    fun `a fresh install has the default settings`() =
        runTest {
            val fresh = settings()

            assertEquals(ContentSettings(), fresh)
            assertEquals(ContentAction.Show, fresh.unknownAction)
            assertEquals(ContentAction.Blur, fresh.matureAction)
            assertEquals(ContentAction.Hide, fresh.restrictedAction)
            assertFalse(fresh.showAdultSources)
            assertFalse(fresh.unrestrictedUnlocked)
        }

    @Test
    fun `an action for each rating round trips`() =
        runTest {
            preferences.setAction(ContentRating.Unknown, ContentAction.Hide)
            preferences.setAction(ContentRating.Mature, ContentAction.Show)
            preferences.setAction(ContentRating.Restricted, ContentAction.Blur)

            val saved = settings()

            assertEquals(ContentAction.Hide, saved.unknownAction)
            assertEquals(ContentAction.Show, saved.matureAction)
            assertEquals(ContentAction.Blur, saved.restrictedAction)
        }

    @Test
    fun `changing one rating leaves the other two alone`() =
        runTest {
            preferences.setAction(ContentRating.Mature, ContentAction.Hide)

            val saved = settings()

            assertEquals(ContentAction.Show, saved.unknownAction)
            assertEquals(ContentAction.Hide, saved.matureAction)
            assertEquals(ContentAction.Hide, saved.restrictedAction)
        }

    @Test
    fun `an action can be changed again`() =
        runTest {
            preferences.setAction(ContentRating.Mature, ContentAction.Hide)
            preferences.setAction(ContentRating.Mature, ContentAction.Show)

            assertEquals(ContentAction.Show, settings().matureAction)
        }

    @Test
    fun `an unknown stored action reads as the default for its rating`() =
        runTest {
            store.edit {
                it[stringPreferencesKey("browse_unknown_action")] = "Sparkle"
                it[stringPreferencesKey("browse_mature_action")] = ""
                it[stringPreferencesKey("browse_restricted_action")] = "show"
            }

            assertEquals(ContentSettings(), settings())
        }

    @Test
    fun `an unknown stored action does not disturb a good one`() =
        runTest {
            preferences.setAction(ContentRating.Unknown, ContentAction.Blur)
            store.edit { it[stringPreferencesKey("browse_mature_action")] = "Sparkle" }

            val saved = settings()

            assertEquals(ContentAction.Blur, saved.unknownAction)
            assertEquals(ContentAction.Blur, saved.matureAction)
        }

    @Test
    fun `actions are stored by name under the browse keys`() =
        runTest {
            preferences.setAction(ContentRating.Unknown, ContentAction.Blur)
            preferences.setAction(ContentRating.Mature, ContentAction.Show)
            preferences.setAction(ContentRating.Restricted, ContentAction.Blur)

            val raw = store.data.first()

            assertEquals("Blur", raw[stringPreferencesKey("browse_unknown_action")])
            assertEquals("Show", raw[stringPreferencesKey("browse_mature_action")])
            assertEquals("Blur", raw[stringPreferencesKey("browse_restricted_action")])
        }

    @Test
    fun `the adult sources switch round trips`() =
        runTest {
            preferences.setShowAdultSources(true)
            assertTrue(settings().showAdultSources)

            preferences.setShowAdultSources(false)
            assertFalse(settings().showAdultSources)
        }

    @Test
    fun `the unlock flag opens and closes again`() =
        runTest {
            preferences.setUnrestrictedUnlocked(true)
            assertTrue(settings().unrestrictedUnlocked)

            preferences.setUnrestrictedUnlocked(false)
            assertFalse(settings().unrestrictedUnlocked)
        }

    @Test
    fun `the two flags are stored under the content keys`() =
        runTest {
            preferences.setShowAdultSources(true)
            preferences.setUnrestrictedUnlocked(true)

            val raw = store.data.first()

            assertEquals(true, raw[booleanPreferencesKey("content_show_adult_sources")])
            assertEquals(true, raw[booleanPreferencesKey("content_unrestricted_unlocked")])
        }

    @Test
    fun `the switch alone reveals nothing until restricted content is unlocked`() =
        runTest {
            preferences.setShowAdultSources(true)
            assertFalse(settings().effectiveShowAdultSources)

            preferences.setUnrestrictedUnlocked(true)
            assertTrue(settings().effectiveShowAdultSources)
        }

    @Test
    fun `the flags and the actions are independent of each other`() =
        runTest {
            preferences.setAction(ContentRating.Restricted, ContentAction.Show)
            preferences.setUnrestrictedUnlocked(true)
            preferences.setShowAdultSources(true)

            val saved = settings()

            assertEquals(ContentAction.Show, saved.restrictedAction)
            assertEquals(ContentAction.Show, saved.unknownAction)
            assertEquals(ContentAction.Blur, saved.matureAction)
        }

    @Test
    fun `observers see each change`() =
        runTest {
            preferences.settings.test {
                assertEquals(ContentSettings(), awaitItem())
                preferences.setAction(ContentRating.Mature, ContentAction.Hide)
                assertEquals(ContentAction.Hide, awaitItem().matureAction)
                preferences.setUnrestrictedUnlocked(true)
                assertTrue(awaitItem().unrestrictedUnlocked)
            }
        }

    @Test
    fun `writing the same value again does not wake observers`() =
        runTest {
            preferences.setAction(ContentRating.Mature, ContentAction.Hide)

            preferences.settings.test {
                awaitItem()
                preferences.setAction(ContentRating.Mature, ContentAction.Hide)
                preferences.setShowAdultSources(true)
                assertTrue(awaitItem().showAdultSources)
                expectNoEvents()
            }
        }

    @Test
    fun `an unrelated preference does not wake observers`() =
        runTest {
            val app: AppPreferences = DataStoreAppPreferences(store)

            preferences.settings.test {
                awaitItem()
                app.setLastRepoUrl("https://example.com/repo")
                app.setAutoUpdateSourcesOnLaunch(false)
                preferences.setShowAdultSources(true)
                assertTrue(awaitItem().showAdultSources)
                expectNoEvents()
            }
        }

    @Test
    fun `the content settings leave the other preferences alone`() =
        runTest {
            val app: AppPreferences = DataStoreAppPreferences(store)
            app.setLastRepoUrl("https://example.com/repo")

            preferences.setAction(ContentRating.Mature, ContentAction.Hide)
            preferences.setUnrestrictedUnlocked(true)

            assertEquals("https://example.com/repo", app.lastRepoUrl.first())
            assertEquals(true, app.autoUpdateSourcesOnLaunch.first())
        }
}
