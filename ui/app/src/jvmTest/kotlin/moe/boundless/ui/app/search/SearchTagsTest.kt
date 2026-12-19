package moe.boundless.ui.app.search

import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchMatchScope
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tests and benchmarks find nodes by these strings, so a rename must fail here first. */
class SearchTagsTest {
    private val constants: Map<String, String> =
        SearchTags::class.java.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .associate { it.name to it.get(null) as String }

    @Test
    fun `the tags the design names are the strings tests use`() {
        assertEquals("search_screen", SearchTags.SCREEN)
        assertEquals("search_field", SearchTags.FIELD)
        assertEquals("search_grid", SearchTags.GRID)
        assertEquals("search_options", SearchTags.OPTIONS)
        assertEquals("search_rail", SearchTags.RAIL)
        assertEquals("search_sheet_done", SearchTags.SHEET_DONE)
        assertEquals("search_recent_0", SearchTags.recent(0))
        assertEquals("search_recent_remove_2", SearchTags.recentRemove(2))
        assertEquals("search_section_a", SearchTags.section("a"))
        assertEquals("search_card_a_m1", SearchTags.card("a", "m1"))
        assertEquals("search_rail_a", SearchTags.rail("a"))
        assertEquals("search_suggestion_a_s1", SearchTags.suggestion("a", "s1"))
        assertEquals("search_sheet_source_a", SearchTags.source("a"))
    }

    @Test
    fun `no two constants share a value and every one starts with the screen prefix`() {
        val values = constants.values.toList()
        assertTrue(values.size >= 20, "found only ${values.size} constants")
        assertEquals(values.size, values.toSet().size, "tags used twice: ${values.groupBy { it }.filterValues { it.size > 1 }.keys}")
        val stray = constants.filterValues { !it.startsWith("search_") }
        assertTrue(stray.isEmpty(), "tags without the prefix: $stray")
    }

    @Test
    fun `a tag built from an enum differs for each entry`() {
        assertEquals(
            SearchMatchScope.entries.size,
            SearchMatchScope.entries
                .map(SearchTags::scope)
                .toSet()
                .size,
        )
        assertEquals(
            SearchContentKind.entries.size,
            SearchContentKind.entries
                .map(SearchTags::kind)
                .toSet()
                .size,
        )
    }

    @Test
    fun `a tag built from an id or an index differs for each one`() {
        val builders: List<(String) -> String> = listOf(SearchTags::section, SearchTags::rail, SearchTags::source)
        val all = builders.flatMap { listOf(it("a"), it("b")) } + listOf(SearchTags.card("a", "1"), SearchTags.card("a", "2"))
        assertEquals(all.size, all.toSet().size)
        val indexed = listOf(SearchTags.recent(0), SearchTags.recent(1), SearchTags.recentRemove(0), SearchTags.recentRemove(1))
        assertEquals(indexed.size, indexed.toSet().size)
    }

    @Test
    fun `a built tag never equals a constant`() {
        val built =
            listOf(SearchTags.section("x"), SearchTags.rail("x"), SearchTags.source("x"), SearchTags.recent(0), SearchTags.card("x", "y"))
        assertTrue(built.none { it in constants.values }, "a built tag equals a constant")
    }
}
