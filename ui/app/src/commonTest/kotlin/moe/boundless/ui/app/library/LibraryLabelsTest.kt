package moe.boundless.ui.app.library

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.feature.library.LibraryTab
import moe.boundless.feature.library.LibraryTabKind
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.library_chip_all
import moe.boundless.ui.app.resources.library_chip_completed
import moe.boundless.ui.app.resources.library_chip_downloaded
import moe.boundless.ui.app.resources.library_chip_started
import moe.boundless.ui.app.resources.library_chip_tracked
import moe.boundless.ui.app.resources.library_chip_unread
import moe.boundless.ui.app.resources.library_status_hiatus
import moe.boundless.ui.app.resources.library_tab_all
import moe.boundless.ui.app.resources.library_tab_uncategorized
import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryLabelsTest {
    @Test
    fun `the All tab is named from the resources`() {
        val tab = LibraryTab("all", LibraryTabKind.All, name = null, titleCount = 4)
        assertEquals(TabLabel.Builtin(Res.string.library_tab_all), tab.label())
    }

    @Test
    fun `the Uncategorized tab is named from the resources`() {
        val tab = LibraryTab("uncategorized", LibraryTabKind.Uncategorized, name = null, titleCount = 2)
        assertEquals(TabLabel.Builtin(Res.string.library_tab_uncategorized), tab.label())
    }

    @Test
    fun `a shelf tab carries its own name`() {
        val tab = LibraryTab("s1", LibraryTabKind.Shelf, name = "Isekai", titleCount = 9)
        assertEquals(TabLabel.Named("Isekai"), tab.label())
    }

    @Test
    fun `a shelf named like a built in tab keeps its name`() {
        val tab = LibraryTab("s2", LibraryTabKind.Shelf, name = "All", titleCount = 1)
        assertEquals(TabLabel.Named("All"), tab.label())
    }

    @Test
    fun `each progress chip has its own word`() {
        assertEquals(Res.string.library_chip_all, LibraryProgressFilter.All.labelRes())
        assertEquals(Res.string.library_chip_unread, LibraryProgressFilter.Unread.labelRes())
        assertEquals(Res.string.library_chip_started, LibraryProgressFilter.Started.labelRes())
        assertEquals(Res.string.library_chip_completed, LibraryProgressFilter.Completed.labelRes())
        assertEquals(Res.string.library_chip_downloaded, LibraryProgressFilter.Downloaded.labelRes())
        assertEquals(Res.string.library_chip_tracked, LibraryProgressFilter.Tracked.labelRes())
    }

    @Test
    fun `every sort key has a word and no two share one`() {
        val words = LibrarySortKey.entries.map { it.labelRes() }
        assertEquals(words.size, words.toSet().size)
    }

    @Test
    fun `every display mode density readout status and type has a word and no group repeats one`() {
        assertEquals(
            LibraryDisplayMode.entries.size,
            LibraryDisplayMode.entries
                .map { it.labelRes() }
                .toSet()
                .size,
        )
        assertEquals(
            LibraryGridDensity.entries.size,
            LibraryGridDensity.entries
                .map { it.labelRes() }
                .toSet()
                .size,
        )
        assertEquals(
            LibraryProgressReadout.entries.size,
            LibraryProgressReadout.entries
                .map { it.nameRes() }
                .toSet()
                .size,
        )
        assertEquals(
            MangaStatus.entries.size,
            MangaStatus.entries
                .map { it.filterLabelRes() }
                .toSet()
                .size,
        )
        assertEquals(
            LibraryContentType.entries.size,
            LibraryContentType.entries
                .map { it.labelRes() }
                .toSet()
                .size,
        )
    }

    @Test
    fun `the status filter offers every status in the enum order`() {
        assertEquals(MangaStatus.entries.toList(), StatusChoices)
    }

    @Test
    fun `hiatus reads on hiatus in the filter`() {
        assertEquals(Res.string.library_status_hiatus, MangaStatus.Hiatus.filterLabelRes())
    }
}
