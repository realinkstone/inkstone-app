package moe.boundless.core.model.search

import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The `SearchPreferencesStore` defaults and the `sourcesToSearch` cases of the Flutter `search_screen_options_test`. */
class SearchSettingsTest {
    private fun source(
        id: String,
        medium: SourceMedium = SourceMedium.Comics,
        enabled: Boolean = true,
    ) = InstalledSource(
        id = id,
        name = "Source $id",
        version = "1",
        repoUrl = "",
        medium = medium,
        description = null,
        website = null,
        iconUrl = null,
        rating = SourceContentRating.Safe,
        language = null,
        sha256 = null,
        hosts = emptyList(),
        settingsSchema = emptyList(),
        enabled = enabled,
    )

    private val sources =
        listOf(source("a", SourceMedium.Comics), source("b", SourceMedium.Novel), source("c", SourceMedium.Both))

    private fun ids(list: List<InstalledSource>) = list.map { it.id }

    @Test
    fun `every default is what the tab did before the options existed`() {
        val settings = SearchSettings()

        assertTrue(settings.saveHistory)
        assertEquals(SearchMatchScope.All, settings.matchScope)
        assertEquals(SearchContentKind.All, settings.contentKind)
        assertTrue(settings.hideEmptySources)
        assertTrue(settings.excludedSourceIds.isEmpty())
        assertFalse(settings.narrowsSearch)
    }

    @Test
    fun `an option that limits the results narrows the search`() {
        assertTrue(SearchSettings(matchScope = SearchMatchScope.Title).narrowsSearch)
        assertTrue(SearchSettings(contentKind = SearchContentKind.Novels).narrowsSearch)
        assertTrue(SearchSettings(excludedSourceIds = setOf("a")).narrowsSearch)
        assertFalse(SearchSettings(saveHistory = false, hideEmptySources = false).narrowsSearch)
    }

    @Test
    fun `nothing is skipped by default`() {
        assertEquals(listOf("a", "b", "c"), ids(SearchSettings().sourcesToSearch(sources)))
    }

    @Test
    fun `Comics is everything that is not a novel and Novels includes a source that offers both`() {
        assertEquals(listOf("a", "c"), ids(SearchSettings(contentKind = SearchContentKind.Comics).sourcesToSearch(sources)))
        assertEquals(listOf("b", "c"), ids(SearchSettings(contentKind = SearchContentKind.Novels).sourcesToSearch(sources)))
    }

    @Test
    fun `Type and the excluded list both remove sources`() {
        val settings = SearchSettings(contentKind = SearchContentKind.Comics, excludedSourceIds = setOf("c"))

        assertEquals(listOf("a"), ids(settings.sourcesToSearch(sources)))
    }

    @Test
    fun `a source the reader switched off is never asked`() {
        assertEquals(listOf("a", "c"), ids(SearchSettings().withExcluded("b", true).sourcesToSearch(sources)))
    }

    @Test
    fun `a source that is switched off in Sources is not asked`() {
        assertEquals(listOf("a"), ids(SearchSettings().sourcesToSearch(listOf(source("a"), source("z", enabled = false)))))
    }

    @Test
    fun `with every source off nothing is asked`() {
        val settings = SearchSettings(excludedSourceIds = setOf("a", "b", "c"))

        assertTrue(settings.sourcesToSearch(sources).isEmpty())
    }

    @Test
    fun `switching a source back on removes it from the excluded list`() {
        val settings = SearchSettings().withExcluded("b", true).withExcluded("b", false)

        assertFalse(settings.isExcluded("b"))
        assertTrue(settings.excludedSourceIds.isEmpty())
    }

    @Test
    fun `stored option names read back and an unknown one reads as the default`() {
        assertEquals(SearchMatchScope.Author, SearchMatchScope.ofStoredName("author"))
        assertEquals(SearchMatchScope.All, SearchMatchScope.ofStoredName("everything"))
        assertEquals(SearchMatchScope.All, SearchMatchScope.ofStoredName(null))
        assertEquals(SearchContentKind.Novels, SearchContentKind.ofStoredName("novels"))
        assertEquals(SearchContentKind.All, SearchContentKind.ofStoredName("graphic"))
        assertEquals("tag", SearchMatchScope.Tag.storedName)
        assertEquals("comics", SearchContentKind.Comics.storedName)
    }
}
