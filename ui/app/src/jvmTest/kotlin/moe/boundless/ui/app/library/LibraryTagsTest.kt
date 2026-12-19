package moe.boundless.ui.app.library

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.UpdatesFeedSettings
import moe.boundless.feature.library.tabs.UpdatesDay
import moe.boundless.ui.app.details.DetailsTags
import moe.boundless.ui.app.search.SearchTags
import moe.boundless.ui.app.updates.UpdatesTags
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tests and benchmarks find nodes by these strings, so a rename must fail here first. */
class LibraryTagsTest {
    private fun constants(owner: Class<*>): Map<String, String> =
        owner.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .associate { "${owner.simpleName}.${it.name}" to it.get(null) as String }

    private fun every(): Map<String, String> =
        listOf(
            LibraryTags::class.java,
            AssignTags::class.java,
            MigrationTargetTags::class.java,
            DetailsTags::class.java,
            UpdatesTags::class.java,
            SearchTags::class.java,
        ).flatMap { constants(it).toList() }
            .toMap()

    @Test
    fun `the tags the design names are the strings tests use`() {
        assertEquals("library_grid", LibraryTags.GRID)
        assertEquals("library_search", LibraryTags.SEARCH)
        assertEquals("library_tab_shelf1", LibraryTags.tab("shelf1"))
        assertEquals("library_card_src:7", LibraryTags.card("src:7"))
        assertEquals("library_selection_bar", LibraryTags.SELECTION_BAR)
        assertEquals("library_selection_close", LibraryTags.SELECTION_CLOSE)
        assertEquals("assign_save", AssignTags.SAVE)
        assertEquals("assign_row_a", AssignTags.row("a"))
        assertEquals("migration_target_x", MigrationTargetTags.target("x"))
    }

    @Test
    fun `no two constants share a value`() {
        val values = every().values.toList()
        assertTrue(values.size > 70, "found only ${values.size} constants")
        val repeated = values.groupBy { it }.filterValues { it.size > 1 }.keys
        assertTrue(repeated.isEmpty(), "tags used twice: $repeated")
    }

    @Test
    fun `every constant starts with the prefix of its screen`() {
        val prefixes = listOf("library_", "assign_", "migration_", "details_", "updates_", "search_")
        val stray = every().filterValues { value -> prefixes.none { value.startsWith(it) } }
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
        distinct(UpdatesDay.entries, UpdatesTags::day)
        distinct(UpdatesFeedSettings.LIMITS, UpdatesTags::limit)
    }

    @Test
    fun `a tag built from an id differs for each id`() {
        val builders: List<(String) -> String> =
            listOf(
                LibraryTags::tab,
                LibraryTags::card,
                LibraryTags::continueCard,
                LibraryTags::filterSource,
                LibraryTags::chapterChoice,
                LibraryTags::badgeSwitch,
                AssignTags::row,
                MigrationTargetTags::target,
            )
        val all = builders.flatMap { listOf(it("a"), it("b")) }
        assertEquals(all.size, all.toSet().size)
    }
}
