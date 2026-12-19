package moe.boundless.core.preferences

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchMatchScope
import moe.boundless.core.model.search.SearchSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Flutter `SearchPreferencesStore` and `SearchHistoryStore`, over the real DataStore keys. */
class SearchPreferencesTest {
    private val store = MemoryPreferencesStore()
    private val preferences: SearchPreferences = DataStoreSearchPreferences(store)
    private val history: SearchHistory = DataStoreSearchHistory(store)

    private suspend fun settings(): SearchSettings = preferences.settings.first()

    private suspend fun recent(): List<String> = history.recent.first()

    @Test
    fun `a fresh install has the defaults the tab always had`() =
        runTest {
            assertEquals(SearchSettings(), settings())
        }

    @Test
    fun `every option round trips`() =
        runTest {
            val chosen =
                SearchSettings(
                    saveHistory = false,
                    matchScope = SearchMatchScope.Tag,
                    contentKind = SearchContentKind.Novels,
                    hideEmptySources = false,
                    excludedSourceIds = setOf("b", "a"),
                    alternateNames = false,
                )

            preferences.update { chosen }

            assertEquals(chosen, settings())
        }

    @Test
    fun `an update changes only the fields it names`() =
        runTest {
            preferences.update { it.copy(matchScope = SearchMatchScope.Author) }
            preferences.update { it.copy(hideEmptySources = false) }
            preferences.update { it.withExcluded("x", true) }

            val saved = settings()

            assertEquals(SearchMatchScope.Author, saved.matchScope)
            assertFalse(saved.hideEmptySources)
            assertTrue(saved.saveHistory)
            assertEquals(setOf("x"), saved.excludedSourceIds)
        }

    @Test
    fun `a name this build does not know reads as the default`() =
        runTest {
            store.edit {
                it[stringPreferencesKey("search_match_scope")] = "everything"
                it[stringPreferencesKey("search_content_kind")] = "graphic"
            }

            assertEquals(SearchSettings(), settings())
        }

    @Test
    fun `the settings flow stays quiet for a write of an unrelated key`() =
        runTest {
            preferences.settings.test {
                assertEquals(SearchSettings(), awaitItem())

                store.edit { it[stringPreferencesKey("something_else")] = "x" }
                expectNoEvents()
            }
        }

    @Test
    fun `a fresh install has no recent searches`() =
        runTest {
            assertEquals(emptyList(), recent())
        }

    @Test
    fun `a remembered query goes first and a repeat in another case replaces it`() =
        runTest {
            history.remember("one piece")
            history.remember("bleach")
            history.remember("ONE PIECE")

            assertEquals(listOf("ONE PIECE", "bleach"), recent())
        }

    @Test
    fun `the history is capped at sixteen`() =
        runTest {
            for (i in 0 until 20) history.remember("query $i")

            val saved = recent()

            assertEquals(16, saved.size)
            assertEquals("query 19", saved.first())
        }

    @Test
    fun `a word typed slowly leaves one entry`() =
        runTest {
            history.remember("naru", typing = true)
            history.remember("naruto", typing = true)

            assertEquals(listOf("naruto"), recent())
        }

    @Test
    fun `removing one query keeps the others and clearing removes all`() =
        runTest {
            history.remember("bleach")
            history.remember("naruto")

            history.remove("naruto")
            assertEquals(listOf("bleach"), recent())

            history.clear()
            assertEquals(emptyList(), recent())
        }

    @Test
    fun `a query with commas and line breaks stays one entry`() =
        runTest {
            history.remember("one, two\nthree")

            assertEquals(listOf("one, two\nthree"), recent())
        }

    @Test
    fun `a blank query is not kept`() =
        runTest {
            history.remember("   ")

            assertEquals(emptyList(), recent())
        }

    @Test
    fun `the history and the options do not disturb each other`() =
        runTest {
            history.remember("naruto")
            preferences.update { it.copy(saveHistory = false) }
            history.clear()

            assertFalse(settings().saveHistory)
            assertEquals(emptyList(), recent())
        }
}
