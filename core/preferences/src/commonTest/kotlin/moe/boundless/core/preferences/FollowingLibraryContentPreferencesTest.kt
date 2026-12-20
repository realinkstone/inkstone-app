package moe.boundless.core.preferences

import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.forLibrary
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The Library reads the Content settings page: a reader who sets every rating to Show finds mature covers shown and restricted titles
 * in the Library, instead of the blur and the hide of a set of choices that no screen could change.
 */
class FollowingLibraryContentPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val browse: ContentPreferences = DataStoreContentPreferences(store)
    private val stored: LibraryContentPreferences = DataStoreLibraryContentPreferences(store)
    private val following: LibraryContentPreferences = FollowingLibraryContentPreferences(stored, browse)

    private suspend fun actions(): LibraryContentSettings = following.actions.first()

    private suspend fun showEveryRating() {
        ContentRating.entries.forEach { browse.setAction(it, ContentAction.Show) }
    }

    // What the Library does with a title of [rating]: the Content settings and the floors, with the Library's actions swapped in.
    private suspend fun libraryActionFor(
        rating: ContentRating,
        signedIn: Boolean,
    ): ContentAction = ContentRules(settings = browse.settings.first(), signedIn = signedIn).forLibrary(actions()).actionFor(rating)

    @Test
    fun `a fresh install has the defaults of the Content settings`() =
        runTest {
            assertEquals(LibraryContentSettings(), actions())
        }

    @Test
    fun `the Library follows every rating the Content settings change`() =
        runTest {
            browse.setAction(ContentRating.Unknown, ContentAction.Hide)
            browse.setAction(ContentRating.Mature, ContentAction.Show)
            browse.setAction(ContentRating.Restricted, ContentAction.Blur)

            assertEquals(LibraryContentSettings(ContentAction.Hide, ContentAction.Show, ContentAction.Blur), actions())
        }

    @Test
    fun `with every rating on Show and the floors open the Library shows mature and restricted titles`() =
        runTest {
            showEveryRating()
            browse.setUnrestrictedUnlocked(true)

            assertEquals(ContentAction.Show, libraryActionFor(ContentRating.Mature, signedIn = true))
            assertEquals(ContentAction.Show, libraryActionFor(ContentRating.Restricted, signedIn = true))
        }

    @Test
    fun `with every rating on Show nothing is hidden signed in or not`() =
        runTest {
            showEveryRating()

            assertEquals(ContentAction.Show, libraryActionFor(ContentRating.Mature, signedIn = false))
            assertEquals(ContentAction.Show, libraryActionFor(ContentRating.Restricted, signedIn = false))
        }

    @Test
    fun `a Library action saved for a backup changes nothing the Library reads`() =
        runTest {
            showEveryRating()

            following.setAction(ContentRating.Mature, ContentAction.Hide)
            following.setAction(ContentRating.Restricted, ContentAction.Blur)

            assertEquals(LibraryContentSettings(ContentAction.Show, ContentAction.Show, ContentAction.Show), actions())
            val raw = store.data.first()
            assertEquals("Hide", raw[stringPreferencesKey("library_mature_action")])
            assertEquals("Blur", raw[stringPreferencesKey("library_restricted_action")])
        }

    @Test
    fun `observers see a Content change and not the unlock or the adult sources switch`() =
        runTest {
            following.actions.test {
                assertEquals(LibraryContentSettings(), awaitItem())
                browse.setUnrestrictedUnlocked(true)
                browse.setShowAdultSources(true)
                browse.setAction(ContentRating.Mature, ContentAction.Show)
                assertEquals(ContentAction.Show, awaitItem().matureAction)
                expectNoEvents()
            }
        }
}
