package moe.boundless.ui.app.library

import moe.boundless.core.model.library.LibrarySort
import moe.boundless.core.model.library.LibrarySortKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SortRulesTest {
    @Test
    fun `the sheet lists the Flutter sorts in the Flutter order`() {
        assertEquals(
            listOf(
                LibrarySortKey.Title,
                LibrarySortKey.DateAdded,
                LibrarySortKey.LastRead,
                LibrarySortKey.ChapterCount,
                LibrarySortKey.TrackerScore,
                LibrarySortKey.LatestUpdated,
                LibrarySortKey.NewChapters,
                LibrarySortKey.UnreadCount,
                LibrarySortKey.ReadingProgress,
                LibrarySortKey.Random,
            ),
            SortRules.keys,
        )
    }

    @Test
    fun `the sheet lists every sort key once`() {
        assertEquals(LibrarySortKey.entries.toSet(), SortRules.keys.toSet())
        assertEquals(LibrarySortKey.entries.size, SortRules.keys.size)
    }

    @Test
    fun `only the sort in force is marked`() {
        val sort = LibrarySort(LibrarySortKey.LastRead, descending = false)
        for (key in SortRules.keys) {
            val expected = if (key == LibrarySortKey.LastRead) SortMark.Ascending else SortMark.None
            assertEquals(expected, SortRules.markOf(sort, key), key.name)
        }
    }

    @Test
    fun `a descending sort shows the descending mark`() {
        assertEquals(SortMark.Descending, SortRules.markOf(LibrarySort(LibrarySortKey.Title, descending = true), LibrarySortKey.Title))
    }

    @Test
    fun `random is marked chosen because a shuffle has no direction`() {
        assertEquals(SortMark.Chosen, SortRules.markOf(LibrarySort(LibrarySortKey.Random), LibrarySortKey.Random))
        assertEquals(SortMark.Chosen, SortRules.markOf(LibrarySort(LibrarySortKey.Random, descending = true), LibrarySortKey.Random))
    }

    @Test
    fun `the direction switch shows for every sort but random`() {
        for (key in SortRules.keys) {
            assertEquals(key != LibrarySortKey.Random, SortRules.showsDirection(LibrarySort(key)), key.name)
        }
        assertFalse(SortRules.showsDirection(LibrarySort(LibrarySortKey.Random, descending = true)))
        assertTrue(SortRules.showsDirection(LibrarySort(LibrarySortKey.Title, descending = true)))
    }
}
