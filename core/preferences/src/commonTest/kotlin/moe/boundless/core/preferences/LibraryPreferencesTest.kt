package moe.boundless.core.preferences

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.library.LibrarySort
import moe.boundless.core.model.library.LibrarySortKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The stored Library tab choices: defaults, round trips and the unknown value rules, over the real DataStore keys. */
class LibraryPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: LibraryPreferences = DataStoreLibraryPreferences(store)

    // Every field away from its default, so a field that is not stored shows as a difference.
    private val changed =
        LibrarySettings(
            sort = LibrarySort(LibrarySortKey.ReadingProgress, descending = true),
            displayMode = LibraryDisplayMode.DetailedList,
            density = LibraryGridDensity.Large,
            badges =
                LibraryBadges(
                    contentRating = false,
                    readingStatus = false,
                    newChapters = false,
                    unreadCount = false,
                    downloadedCount = false,
                ),
            progressReadout = LibraryProgressReadout.ChaptersLeft,
            showFilterChips = false,
            contentType = LibraryContentType.Novels,
            showContinueRail = false,
            showAllTab = false,
        )

    private suspend fun settings(): LibrarySettings = preferences.settings.first()

    private suspend fun storedKeys(): Set<String> =
        store.data
            .first()
            .asMap()
            .keys
            .map { it.name }
            .toSet()

    @Test
    fun `a fresh install has the default settings`() =
        runTest {
            val fresh = settings()

            assertEquals(LibrarySettings(), fresh)
            assertEquals(LibrarySort(LibrarySortKey.Title, descending = false), fresh.sort)
            assertEquals(LibraryDisplayMode.Grid, fresh.displayMode)
            assertEquals(LibraryGridDensity.Medium, fresh.density)
            assertEquals(LibraryBadges(), fresh.badges)
            assertEquals(LibraryProgressReadout.None, fresh.progressReadout)
            assertTrue(fresh.showFilterChips)
            assertEquals(LibraryContentType.All, fresh.contentType)
            assertTrue(fresh.showContinueRail)
            assertTrue(fresh.showAllTab)
        }

    @Test
    fun `the test value differs from the default in every field`() {
        val defaults = LibrarySettings()

        assertNotEquals(defaults.sort.key, changed.sort.key)
        assertNotEquals(defaults.sort.descending, changed.sort.descending)
        assertNotEquals(defaults.displayMode, changed.displayMode)
        assertNotEquals(defaults.density, changed.density)
        assertNotEquals(defaults.badges.contentRating, changed.badges.contentRating)
        assertNotEquals(defaults.badges.readingStatus, changed.badges.readingStatus)
        assertNotEquals(defaults.badges.newChapters, changed.badges.newChapters)
        assertNotEquals(defaults.badges.unreadCount, changed.badges.unreadCount)
        assertNotEquals(defaults.badges.downloadedCount, changed.badges.downloadedCount)
        assertNotEquals(defaults.progressReadout, changed.progressReadout)
        assertNotEquals(defaults.showFilterChips, changed.showFilterChips)
        assertNotEquals(defaults.contentType, changed.contentType)
        assertNotEquals(defaults.showContinueRail, changed.showContinueRail)
        assertNotEquals(defaults.showAllTab, changed.showAllTab)
    }

    @Test
    fun `every field round trips`() =
        runTest {
            preferences.update { changed }

            assertEquals(changed, settings())
        }

    @Test
    fun `every value of every choice round trips`() =
        runTest {
            LibrarySortKey.entries.forEach { key ->
                preferences.update { it.copy(sort = LibrarySort(key, descending = false)) }
                assertEquals(key, settings().sort.key)
            }
            LibraryDisplayMode.entries.forEach { mode ->
                preferences.update { it.copy(displayMode = mode) }
                assertEquals(mode, settings().displayMode)
            }
            LibraryGridDensity.entries.forEach { density ->
                preferences.update { it.copy(density = density) }
                assertEquals(density, settings().density)
            }
            LibraryProgressReadout.entries.forEach { readout ->
                preferences.update { it.copy(progressReadout = readout) }
                assertEquals(readout, settings().progressReadout)
            }
            LibraryContentType.entries.forEach { type ->
                preferences.update { it.copy(contentType = type) }
                assertEquals(type, settings().contentType)
            }
        }

    @Test
    fun `each badge is a switch of its own`() =
        runTest {
            preferences.update { it.copy(badges = it.badges.copy(unreadCount = false)) }
            assertEquals(LibraryBadges(unreadCount = false), settings().badges)

            preferences.update { it.copy(badges = it.badges.copy(contentRating = false)) }
            assertEquals(LibraryBadges(unreadCount = false, contentRating = false), settings().badges)
        }

    @Test
    fun `choices are stored by name under the library keys`() =
        runTest {
            preferences.update { changed }

            val raw = store.data.first()

            assertEquals("ReadingProgress", raw[stringPreferencesKey("library_sort_key")])
            assertEquals(true, raw[booleanPreferencesKey("library_sort_desc")])
            assertEquals("DetailedList", raw[stringPreferencesKey("library_display_mode")])
            assertEquals("Large", raw[stringPreferencesKey("library_density")])
            assertEquals(false, raw[booleanPreferencesKey("library_badge_content_rating")])
            assertEquals(false, raw[booleanPreferencesKey("library_badge_reading_status")])
            assertEquals(false, raw[booleanPreferencesKey("library_badge_new_chapters")])
            assertEquals(false, raw[booleanPreferencesKey("library_badge_unread_count")])
            assertEquals(false, raw[booleanPreferencesKey("library_badge_downloaded_count")])
            assertEquals("ChaptersLeft", raw[stringPreferencesKey("library_progress_readout")])
            assertEquals(false, raw[booleanPreferencesKey("library_show_filter_chips")])
            assertEquals("Novels", raw[stringPreferencesKey("library_content_type")])
            assertEquals(false, raw[booleanPreferencesKey("library_show_continue_rail")])
            assertEquals(false, raw[booleanPreferencesKey("library_show_all_tab")])
        }

    @Test
    fun `a stored value this build does not know reads as the default of its field`() =
        runTest {
            store.edit {
                it[stringPreferencesKey("library_sort_key")] = "Sparkle"
                it[stringPreferencesKey("library_display_mode")] = "Mosaic"
                it[stringPreferencesKey("library_density")] = ""
                it[stringPreferencesKey("library_progress_readout")] = "title"
                it[stringPreferencesKey("library_content_type")] = "Manhwa"
            }

            assertEquals(LibrarySettings(), settings())
        }

    @Test
    fun `an unknown value does not disturb the good ones beside it`() =
        runTest {
            store.edit {
                it[stringPreferencesKey("library_display_mode")] = "Mosaic"
                it[stringPreferencesKey("library_density")] = "Large"
                it[booleanPreferencesKey("library_show_all_tab")] = false
            }

            val saved = settings()

            assertEquals(LibraryDisplayMode.Grid, saved.displayMode)
            assertEquals(LibraryGridDensity.Large, saved.density)
            assertFalse(saved.showAllTab)
        }

    @Test
    fun `a value of the wrong type reads as the default`() =
        runTest {
            store.edit {
                it[stringPreferencesKey("library_show_filter_chips")] = "no"
                it[booleanPreferencesKey("library_density")] = true
                it[intPreferencesKey("library_sort_key")] = 3
                it[intPreferencesKey("library_sort_desc")] = 1
            }

            assertEquals(LibrarySettings(), settings())
        }

    @Test
    fun `a file with only other keys loads the defaults`() =
        runTest {
            store.edit { it[stringPreferencesKey("last_repo_url")] = "https://example.com/repo" }

            assertEquals(LibrarySettings(), settings())
        }

    @Test
    fun `update changes only the fields it names and keeps the others`() =
        runTest {
            preferences.update { changed }

            preferences.update { it.copy(density = LibraryGridDensity.Compact) }

            assertEquals(changed.copy(density = LibraryGridDensity.Compact), settings())
        }

    @Test
    fun `update writes only the keys of the fields that changed`() =
        runTest {
            preferences.update { it.copy(density = LibraryGridDensity.Large) }

            assertEquals(setOf("library_density"), storedKeys())

            preferences.update { it.copy(sort = it.sort.copy(descending = true), showAllTab = false) }

            assertEquals(setOf("library_density", "library_sort_desc", "library_show_all_tab"), storedKeys())
        }

    @Test
    fun `update that changes nothing writes nothing`() =
        runTest {
            preferences.update { it }
            preferences.update { it.copy(density = LibraryGridDensity.Medium) }

            assertTrue(storedKeys().isEmpty())
        }

    @Test
    fun `update sees what the earlier update wrote`() =
        runTest {
            preferences.update { it.copy(density = LibraryGridDensity.Large) }

            var seen: LibraryGridDensity? = null
            preferences.update {
                seen = it.density
                it
            }

            assertEquals(LibraryGridDensity.Large, seen)
        }

    @Test
    fun `an unknown stored value stays put until its field is changed`() =
        runTest {
            store.edit { it[stringPreferencesKey("library_density")] = "Mosaic" }

            preferences.update { it.copy(showAllTab = false) }
            assertEquals("Mosaic", store.data.first()[stringPreferencesKey("library_density")])

            preferences.update { it.copy(density = LibraryGridDensity.Large) }
            assertEquals(LibraryGridDensity.Large, settings().density)
        }

    @Test
    fun `two writers of different fields do not lose each other's keys`() =
        runTest {
            val first = launch { repeat(WRITES) { index -> preferences.update { it.copy(showAllTab = index % 2 == 1) } } }
            val second =
                launch {
                    repeat(WRITES) { index -> preferences.update { it.copy(density = LibraryGridDensity.entries[(index + 1) % 3]) } }
                }
            first.join()
            second.join()

            val saved = settings()

            assertFalse(saved.showAllTab)
            assertEquals(LibraryGridDensity.Compact, saved.density)
        }

    @Test
    fun `observers see each change`() =
        runTest {
            preferences.settings.test {
                assertEquals(LibrarySettings(), awaitItem())
                preferences.update { it.copy(density = LibraryGridDensity.Large) }
                assertEquals(LibraryGridDensity.Large, awaitItem().density)
                preferences.update { it.copy(showContinueRail = false) }
                assertFalse(awaitItem().showContinueRail)
            }
        }

    @Test
    fun `writing the same value again does not wake observers`() =
        runTest {
            preferences.update { it.copy(density = LibraryGridDensity.Large) }

            preferences.settings.test {
                awaitItem()
                preferences.update { it.copy(density = LibraryGridDensity.Large) }
                preferences.update { it.copy(showAllTab = false) }
                assertFalse(awaitItem().showAllTab)
                expectNoEvents()
            }
        }

    @Test
    fun `a write of an unrelated key does not wake observers`() =
        runTest {
            val app: AppPreferences = DataStoreAppPreferences(store)
            val content: ContentPreferences = DataStoreContentPreferences(store)
            val history: HistoryPreferences = DataStoreHistoryPreferences(store)

            preferences.settings.test {
                awaitItem()
                app.setLastRepoUrl("https://example.com/repo")
                content.setAction(ContentRating.Mature, ContentAction.Hide)
                history.update { it.copy(groupByDate = false) }
                DataStoreLibraryContentPreferences(store).setAction(ContentRating.Unknown, ContentAction.Blur)
                preferences.update { it.copy(showAllTab = false) }
                assertFalse(awaitItem().showAllTab)
                expectNoEvents()
            }
        }

    @Test
    fun `the library settings leave the other preferences alone`() =
        runTest {
            val app: AppPreferences = DataStoreAppPreferences(store)
            app.setLastRepoUrl("https://example.com/repo")

            preferences.update { changed }

            assertEquals("https://example.com/repo", app.lastRepoUrl.first())
            assertEquals(true, app.autoUpdateSourcesOnLaunch.first())
        }

    private companion object {
        const val WRITES = 51
    }
}
