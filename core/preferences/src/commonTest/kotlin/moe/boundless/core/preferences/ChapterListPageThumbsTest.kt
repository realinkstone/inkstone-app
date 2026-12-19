package moe.boundless.core.preferences

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.reader.PageThumbAspect
import moe.boundless.core.model.reader.PageThumbSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The thumbnail options of the reader's Pages tab, kept with the other chapter list choices. */
class ChapterListPageThumbsTest {
    private val store = MemoryPreferencesStore()
    private val preferences: ChapterListPreferences = DataStoreChapterListPreferences(store)

    private suspend fun settings(): ChapterListSettings = preferences.settings.first()

    @Test
    fun `a fresh install shows medium portrait thumbnails`() =
        runTest {
            assertEquals(PageThumbSize.Medium, settings().pageThumbSize)
            assertEquals(PageThumbAspect.Portrait, settings().pageThumbAspect)
        }

    @Test
    fun `the size and the shape round trip and leave each other and hide read alone`() =
        runTest {
            preferences.setHideRead(true)
            preferences.setPageThumbSize(PageThumbSize.Large)
            preferences.setPageThumbAspect(PageThumbAspect.Square)

            val saved = settings()

            assertEquals(PageThumbSize.Large, saved.pageThumbSize)
            assertEquals(PageThumbAspect.Square, saved.pageThumbAspect)
            assertTrue(saved.hideRead)
        }

    @Test
    fun `the options are stored by their lower case names`() =
        runTest {
            preferences.setPageThumbSize(PageThumbSize.Small)
            preferences.setPageThumbAspect(PageThumbAspect.Tall)

            val raw = store.data.first()

            assertEquals("small", raw[stringPreferencesKey("chapter_page_thumb_size")])
            assertEquals("tall", raw[stringPreferencesKey("chapter_page_thumb_aspect")])
        }

    @Test
    fun `an unknown stored name reads as the default`() =
        runTest {
            store.edit {
                it[stringPreferencesKey("chapter_page_thumb_size")] = "enormous"
                it[stringPreferencesKey("chapter_page_thumb_aspect")] = "wide"
            }

            assertEquals(ChapterListSettings(), settings())
        }

    @Test
    fun `observers see a change of thumbnail size`() =
        runTest {
            preferences.settings.test {
                assertEquals(PageThumbSize.Medium, awaitItem().pageThumbSize)
                preferences.setPageThumbSize(PageThumbSize.Small)
                assertEquals(PageThumbSize.Small, awaitItem().pageThumbSize)
            }
        }
}
