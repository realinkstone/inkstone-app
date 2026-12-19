package moe.boundless.kmp.library

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySortKey
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tests and benchmarks find nodes by these strings, so a rename must fail here first. */
class LibraryTagsTest {
    private fun constants(): Map<String, String> =
        LibraryTags::class.java.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .associate { it.name to it.get(null) as String }

    @Test
    fun `the tags the design names are the strings tests use`() {
        assertEquals("library_grid", LibraryTags.GRID)
        assertEquals("library_search", LibraryTags.SEARCH)
        assertEquals("library_tab_shelf1", LibraryTags.tab("shelf1"))
        assertEquals("library_card_src:7", LibraryTags.card("src:7"))
        assertEquals("library_selection_bar", LibraryTags.SELECTION_BAR)
        assertEquals("library_selection_close", LibraryTags.SELECTION_CLOSE)
        assertEquals("categories_list", LibraryTags.CATEGORIES_LIST)
        assertEquals("assign_save", LibraryTags.ASSIGN_SAVE)
    }

    @Test
    fun `no two constants share a value`() {
        val values = constants().values.toList()
        assertTrue(values.size > 80, "found only ${values.size} constants")
        val repeated = values.groupBy { it }.filterValues { it.size > 1 }.keys
        assertTrue(repeated.isEmpty(), "tags used twice: $repeated")
    }

    @Test
    fun `every constant starts with the prefix of its screen`() {
        val prefixes = listOf("library_", "categories_", "assign_")
        val stray = constants().filterValues { value -> prefixes.none { value.startsWith(it) } }
        assertTrue(stray.isEmpty(), "tags without a screen prefix: $stray")
    }

    @Test
    fun `a tag built from an enum differs for each entry`() {
        fun <T> distinct(
            entries: Collection<T>,
            tag: (T) -> String,
        ) = assertEquals(entries.size, entries.map(tag).toSet().size)
        distinct(LibraryProgressFilter.entries, LibraryTags::chip)
        distinct(LibrarySortKey.entries, LibraryTags::sortKey)
        distinct(LibraryDisplayMode.entries, LibraryTags::displayMode)
        distinct(LibraryGridDensity.entries, LibraryTags::density)
        distinct(LibraryProgressReadout.entries, LibraryTags::readout)
        distinct(MangaStatus.entries, LibraryTags::filterStatus)
        distinct(LibraryContentType.entries, LibraryTags::filterType)
        distinct(CategorySortMode.entries, LibraryTags::categorySortMode)
    }

    @Test
    fun `a tag built from an id differs for each id`() {
        val builders: List<(String) -> String> =
            listOf(
                LibraryTags::tab,
                LibraryTags::card,
                LibraryTags::continueCard,
                LibraryTags::categoryRow,
                LibraryTags::categoryToggle,
                LibraryTags::categoryMenu,
                LibraryTags::categoryRename,
                LibraryTags::categoryMoveUp,
                LibraryTags::categoryMoveDown,
                LibraryTags::categoryDelete,
                LibraryTags::categoryDrag,
                LibraryTags::categoryTrack,
                LibraryTags::categoryShow,
                LibraryTags::categorySort,
                LibraryTags::assignRow,
                LibraryTags::updatesShelf,
                LibraryTags::updatesSource,
                LibraryTags::filterSource,
                LibraryTags::chapterChoice,
                LibraryTags::badgeSwitch,
            )
        val all = builders.flatMap { listOf(it("a"), it("b")) }
        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun `the interval segments have a tag each`() {
        assertEquals("library_updates_interval_6", LibraryTags.updatesInterval(6))
        assertTrue(LibraryTags.updatesInterval(1) != LibraryTags.updatesInterval(3))
    }
}
