package moe.boundless.kmp.search

import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchMatchScope
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tests and benchmarks find nodes by these strings, so a rename must fail here first. */
class SearchTagsTest {
    private fun constants(): Map<String, String> =
        SearchTags::class.java.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .associate { it.name to it.get(null) as String }

    @Test
    fun `the tags the design names are the strings tests use`() {
        assertEquals("search_field", SearchTags.FIELD)
        assertEquals("search_options", SearchTags.OPTIONS)
        assertEquals("search_recent_0", SearchTags.recent(0))
        assertEquals("search_section_alpha", SearchTags.section("alpha"))
        assertEquals("search_card_alpha_m1", SearchTags.card("alpha", "m1"))
    }

    @Test
    fun `no two constants share a value`() {
        val values = constants().values.toList()
        assertTrue(values.size > 15, "found only ${values.size} constants")
        val repeated = values.groupBy { it }.filterValues { it.size > 1 }.keys
        assertTrue(repeated.isEmpty(), "tags used twice: $repeated")
    }

    @Test
    fun `every constant starts with the search prefix`() {
        val stray = constants().filterValues { !it.startsWith("search_") }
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
    fun `a tag built from an id differs for each id`() {
        val builders: List<(String) -> String> = listOf(SearchTags::section, SearchTags::source)
        val all = builders.flatMap { listOf(it("a"), it("b")) }
        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun `a card tag names its source and its title`() {
        assertTrue(SearchTags.card("a", "1") != SearchTags.card("a", "2"))
        assertTrue(SearchTags.card("a", "1") != SearchTags.card("b", "1"))
        assertTrue(SearchTags.suggestion("a", "1") != SearchTags.suggestion("a", "2"))
    }

    @Test
    fun `a recent row and its cross never share a tag`() {
        val rows = (0..15).map(SearchTags::recent)
        val crosses = (0..15).map(SearchTags::recentRemove)
        assertEquals(32, (rows + crosses).toSet().size)
    }

    @Test
    fun `no built tag equals a constant`() {
        val built =
            buildList {
                (0..15).forEach { add(SearchTags.recent(it)) }
                (0..15).forEach { add(SearchTags.recentRemove(it)) }
                add(SearchTags.section("clear"))
                add(SearchTags.card("a", "b"))
                add(SearchTags.suggestion("a", "b"))
                SearchMatchScope.entries.forEach { add(SearchTags.scope(it)) }
                SearchContentKind.entries.forEach { add(SearchTags.kind(it)) }
                add(SearchTags.source("a"))
            }
        val clashes = built.filter { it in constants().values }
        assertTrue(clashes.isEmpty(), "built tags equal to a constant: $clashes")
        assertEquals(built.size, built.toSet().size)
    }
}
