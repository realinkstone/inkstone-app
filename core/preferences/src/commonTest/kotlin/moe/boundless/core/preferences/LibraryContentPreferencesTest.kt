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
import moe.boundless.core.model.library.LibraryContentSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The stored content actions of the Library surface, kept beside the browse ones without touching them. */
class LibraryContentPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: LibraryContentPreferences = DataStoreLibraryContentPreferences(store)
    private val browse: ContentPreferences = DataStoreContentPreferences(store)

    private suspend fun actions(): LibraryContentSettings = preferences.actions.first()

    @Test
    fun `a fresh install has the default actions`() =
        runTest {
            val fresh = actions()

            assertEquals(LibraryContentSettings(), fresh)
            assertEquals(ContentAction.Show, fresh.unknownAction)
            assertEquals(ContentAction.Blur, fresh.matureAction)
            assertEquals(ContentAction.Hide, fresh.restrictedAction)
        }

    @Test
    fun `the defaults are the same as the browse ones`() =
        runTest {
            val browseDefaults = ContentSettings()

            assertEquals(browseDefaults.unknownAction, actions().unknownAction)
            assertEquals(browseDefaults.matureAction, actions().matureAction)
            assertEquals(browseDefaults.restrictedAction, actions().restrictedAction)
        }

    @Test
    fun `an action for each rating round trips`() =
        runTest {
            preferences.setAction(ContentRating.Unknown, ContentAction.Hide)
            preferences.setAction(ContentRating.Mature, ContentAction.Show)
            preferences.setAction(ContentRating.Restricted, ContentAction.Blur)

            assertEquals(LibraryContentSettings(ContentAction.Hide, ContentAction.Show, ContentAction.Blur), actions())
        }

    @Test
    fun `every action of every rating round trips`() =
        runTest {
            ContentRating.entries.forEach { rating ->
                ContentAction.entries.forEach { action ->
                    preferences.setAction(rating, action)

                    assertEquals(action, actions().actionOf(rating))
                }
            }
        }

    @Test
    fun `changing one rating leaves the other two alone`() =
        runTest {
            preferences.setAction(ContentRating.Mature, ContentAction.Hide)

            assertEquals(LibraryContentSettings(ContentAction.Show, ContentAction.Hide, ContentAction.Hide), actions())
        }

    @Test
    fun `actions are stored by name under the library keys`() =
        runTest {
            preferences.setAction(ContentRating.Unknown, ContentAction.Blur)
            preferences.setAction(ContentRating.Mature, ContentAction.Show)
            preferences.setAction(ContentRating.Restricted, ContentAction.Blur)

            val raw = store.data.first()

            assertEquals("Blur", raw[stringPreferencesKey("library_unknown_action")])
            assertEquals("Show", raw[stringPreferencesKey("library_mature_action")])
            assertEquals("Blur", raw[stringPreferencesKey("library_restricted_action")])
        }

    @Test
    fun `an unknown stored action reads as the default for its rating`() =
        runTest {
            store.edit {
                it[stringPreferencesKey("library_unknown_action")] = "Sparkle"
                it[stringPreferencesKey("library_mature_action")] = ""
                it[stringPreferencesKey("library_restricted_action")] = "show"
            }

            assertEquals(LibraryContentSettings(), actions())
        }

    @Test
    fun `an action of the wrong type reads as the default`() =
        runTest {
            store.edit { it[booleanPreferencesKey("library_mature_action")] = true }

            assertEquals(LibraryContentSettings(), actions())
        }

    @Test
    fun `an unknown stored action does not disturb a good one`() =
        runTest {
            preferences.setAction(ContentRating.Unknown, ContentAction.Blur)
            store.edit { it[stringPreferencesKey("library_mature_action")] = "Sparkle" }

            val saved = actions()

            assertEquals(ContentAction.Blur, saved.unknownAction)
            assertEquals(ContentAction.Blur, saved.matureAction)
        }

    @Test
    fun `the library actions round trip beside the browse ones without touching them`() =
        runTest {
            browse.setAction(ContentRating.Unknown, ContentAction.Hide)
            browse.setAction(ContentRating.Mature, ContentAction.Show)
            browse.setAction(ContentRating.Restricted, ContentAction.Blur)

            preferences.setAction(ContentRating.Unknown, ContentAction.Blur)
            preferences.setAction(ContentRating.Mature, ContentAction.Hide)
            preferences.setAction(ContentRating.Restricted, ContentAction.Show)

            val browseSaved = browse.settings.first()
            assertEquals(ContentAction.Hide, browseSaved.unknownAction)
            assertEquals(ContentAction.Show, browseSaved.matureAction)
            assertEquals(ContentAction.Blur, browseSaved.restrictedAction)
            assertEquals(LibraryContentSettings(ContentAction.Blur, ContentAction.Hide, ContentAction.Show), actions())
        }

    @Test
    fun `a browse write leaves the library actions alone`() =
        runTest {
            preferences.setAction(ContentRating.Mature, ContentAction.Show)

            browse.setAction(ContentRating.Mature, ContentAction.Hide)
            browse.setShowAdultSources(true)
            browse.setUnrestrictedUnlocked(true)

            assertEquals(ContentAction.Show, actions().matureAction)
            assertEquals(ContentAction.Hide, browse.settings.first().matureAction)
        }

    @Test
    fun `the two sets use different keys`() =
        runTest {
            preferences.setAction(ContentRating.Mature, ContentAction.Show)
            browse.setAction(ContentRating.Mature, ContentAction.Hide)

            val names =
                store.data
                    .first()
                    .asMap()
                    .keys
                    .map { it.name }
                    .toSet()

            assertEquals(setOf("library_mature_action", "browse_mature_action"), names)
        }

    @Test
    fun `observers see each change`() =
        runTest {
            preferences.actions.test {
                assertEquals(LibraryContentSettings(), awaitItem())
                preferences.setAction(ContentRating.Mature, ContentAction.Hide)
                assertEquals(ContentAction.Hide, awaitItem().matureAction)
                preferences.setAction(ContentRating.Unknown, ContentAction.Blur)
                assertEquals(ContentAction.Blur, awaitItem().unknownAction)
            }
        }

    @Test
    fun `writing the same value again does not wake observers`() =
        runTest {
            preferences.setAction(ContentRating.Mature, ContentAction.Hide)

            preferences.actions.test {
                awaitItem()
                preferences.setAction(ContentRating.Mature, ContentAction.Hide)
                preferences.setAction(ContentRating.Unknown, ContentAction.Hide)
                assertEquals(ContentAction.Hide, awaitItem().unknownAction)
                expectNoEvents()
            }
        }

    @Test
    fun `a write of an unrelated key does not wake observers`() =
        runTest {
            val app: AppPreferences = DataStoreAppPreferences(store)

            preferences.actions.test {
                awaitItem()
                app.setLastRepoUrl("https://example.com/repo")
                browse.setAction(ContentRating.Mature, ContentAction.Show)
                browse.setUnrestrictedUnlocked(true)
                DataStoreLibraryPreferences(store).update { it.copy(showAllTab = false) }
                preferences.setAction(ContentRating.Restricted, ContentAction.Blur)
                assertEquals(ContentAction.Blur, awaitItem().restrictedAction)
                expectNoEvents()
            }
        }

    @Test
    fun `the unlock and the adult sources switch are not touched by the library actions`() =
        runTest {
            browse.setUnrestrictedUnlocked(true)
            browse.setShowAdultSources(true)

            preferences.setAction(ContentRating.Restricted, ContentAction.Show)

            assertTrue(browse.settings.first().unrestrictedUnlocked)
            assertTrue(browse.settings.first().showAdultSources)
        }

    private fun LibraryContentSettings.actionOf(rating: ContentRating): ContentAction =
        when (rating) {
            ContentRating.Unknown -> unknownAction
            ContentRating.Mature -> matureAction
            ContentRating.Restricted -> restrictedAction
        }
}
