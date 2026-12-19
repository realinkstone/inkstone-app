package moe.boundless.ui.app.library

import moe.boundless.feature.library.LibraryEmptyReason
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.library_empty_all_hidden
import moe.boundless.ui.app.resources.library_empty_browse
import moe.boundless.ui.app.resources.library_empty_clear
import moe.boundless.ui.app.resources.library_empty_import
import moe.boundless.ui.app.resources.library_empty_no_matches
import moe.boundless.ui.app.resources.library_empty_no_matches_search
import moe.boundless.ui.app.resources.library_empty_no_titles
import moe.boundless.ui.app.resources.library_empty_tab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EmptyRulesTest {
    @Test
    fun `an empty library offers Browse and importing files`() {
        val spec = EmptyRules.of(LibraryEmptyReason.NoTitles, search = "")
        assertEquals(Res.string.library_empty_no_titles, spec.titleRes)
        assertEquals(EmptyAction.Browse, spec.action)
        assertEquals(Res.string.library_empty_browse, spec.actionRes)
        assertEquals(EmptyAction.ImportFiles, spec.secondary)
        assertEquals(Res.string.library_empty_import, spec.secondaryRes)
    }

    @Test
    fun `only an empty library has a second button`() {
        val others = LibraryEmptyReason.entries.filter { it != LibraryEmptyReason.NoTitles }
        others.forEach { assertNull(EmptyRules.of(it, search = "").secondary) }
    }

    @Test
    fun `an empty shelf offers nothing`() {
        val spec = EmptyRules.of(LibraryEmptyReason.TabEmpty, search = "")
        assertEquals(Res.string.library_empty_tab, spec.titleRes)
        assertNull(spec.action)
        assertNull(spec.actionRes)
    }

    @Test
    fun `filters that match nothing offer Clear filters`() {
        val spec = EmptyRules.of(LibraryEmptyReason.NoMatches, search = "")
        assertEquals(Res.string.library_empty_no_matches, spec.titleRes)
        assertEquals(EmptyAction.ClearFilters, spec.action)
        assertEquals(Res.string.library_empty_clear, spec.actionRes)
        assertNull(spec.text)
    }

    @Test
    fun `a search that matches nothing is quoted back`() {
        val spec = EmptyRules.of(LibraryEmptyReason.NoMatches, search = "  dragon  ")
        assertEquals(Res.string.library_empty_no_matches_search, spec.titleRes)
        assertEquals("dragon", spec.text)
        assertEquals(EmptyAction.ClearFilters, spec.action)
    }

    @Test
    fun `a search of spaces is not quoted back`() {
        assertEquals(Res.string.library_empty_no_matches, EmptyRules.of(LibraryEmptyReason.NoMatches, search = "   ").titleRes)
    }

    @Test
    fun `titles hidden by the content rules offer nothing`() {
        val spec = EmptyRules.of(LibraryEmptyReason.AllHidden, search = "")
        assertEquals(Res.string.library_empty_all_hidden, spec.titleRes)
        assertNull(spec.action)
    }

    @Test
    fun `every reason has its own words`() {
        val titles = LibraryEmptyReason.entries.map { EmptyRules.of(it, search = "").titleRes }
        assertEquals(LibraryEmptyReason.entries.size, titles.toSet().size)
    }
}
