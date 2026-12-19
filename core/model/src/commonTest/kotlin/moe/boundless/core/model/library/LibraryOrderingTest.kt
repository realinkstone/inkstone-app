package moe.boundless.core.model.library

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceMedium
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Ports of `library_query_test.dart` and `library_filters_test.dart`, over rows instead of items and lookups. */
class LibraryOrderingTest {
    private fun sort(
        rows: List<LibraryRow>,
        key: LibrarySortKey,
        descending: Boolean = false,
    ): List<LibraryRow> = LibraryOrdering.sort(rows, LibraryOrder.of(LibrarySort(key, descending), seed = 7L))

    @Test
    fun `every key puts pinned titles first in both directions`() {
        val rows =
            listOf(
                row("a", known = 5, score = 9.0, newCount = 4, read = 1),
                row("b", known = 9, score = 3.0, newCount = 1, pinned = true),
                row("c", known = 1, score = 6.0, newCount = 8, read = 1),
                row("d", known = 7, score = 1.0, newCount = 0, pinned = true),
            )

        for (key in LibrarySortKey.entries) {
            for (descending in listOf(false, true)) {
                val sorted = sort(rows, key, descending)

                assertTrue(sorted.take(2).all { it.pinned }, "$key descending=$descending")
                assertEquals(rows.size, sorted.size)
            }
        }
    }

    @Test
    fun `ties fall back to title then id whatever the input order`() {
        val a = row("1", title = "Same", known = 3)
        val b = row("2", title = "Same", known = 3)
        val c = row("3", title = "Other", known = 3)

        assertEquals(listOf("3", "1", "2"), sort(listOf(a, b, c), LibrarySortKey.ChapterCount).ids())
        assertEquals(listOf("3", "1", "2"), sort(listOf(c, b, a), LibrarySortKey.ChapterCount).ids())
    }

    @Test
    fun `ties break in the direction of the sort so one index serves both`() {
        val a = row("1", title = "Same", known = 3)
        val b = row("2", title = "Same", known = 3)
        val c = row("3", title = "Other", known = 3)

        assertEquals(listOf("2", "1", "3"), sort(listOf(a, b, c), LibrarySortKey.ChapterCount, descending = true).ids())
    }

    @Test
    fun `title sort ignores case and reverses`() {
        val rows = listOf(row("1", title = "banana"), row("2", title = "Apple"), row("3", title = "cherry"))

        assertEquals(listOf("2", "1", "3"), sort(rows, LibrarySortKey.Title).ids())
        assertEquals(listOf("3", "1", "2"), sort(rows, LibrarySortKey.Title, descending = true).ids())
    }

    @Test
    fun `last read keys by source and manga so equal titles do not collide`() {
        val one = row("1", title = "Twin", source = "x", lastRead = 100)
        val two = row("1", title = "Twin", source = "y", lastRead = 900)
        val never = row("2", title = "Never")

        val sorted = sort(listOf(two, one, never), LibrarySortKey.LastRead)

        assertEquals(listOf("src:2", "x:1", "y:1"), sorted.map { it.key })
    }

    @Test
    fun `unread count orders by unread and reverses`() {
        val rows = listOf(row("a", known = 10, read = 9), row("b", known = 10, read = 2), row("c"))

        assertEquals(listOf("c", "a", "b"), sort(rows, LibrarySortKey.UnreadCount).ids())
        assertEquals(listOf("b", "a", "c"), sort(rows, LibrarySortKey.UnreadCount, descending = true).ids())
    }

    @Test
    fun `new chapters orders by the badge count`() {
        val rows = listOf(row("a", newCount = 2), row("b", newCount = 9), row("c"))

        assertEquals(listOf("b", "a", "c"), sort(rows, LibrarySortKey.NewChapters, descending = true).ids())
    }

    @Test
    fun `a title with no known total sorts below one with zero chapters`() {
        val rows = listOf(row("zero", known = 0), row("blind"), row("some", known = 4))

        assertEquals(listOf("blind", "zero", "some"), sort(rows, LibrarySortKey.ChapterCount).ids())
        assertEquals(listOf("some", "zero", "blind"), sort(rows, LibrarySortKey.ChapterCount, descending = true).ids())
    }

    @Test
    fun `a missing score and a missing date sort as the lowest`() {
        val rows = listOf(row("a", score = 5.0, latest = 300), row("b", latest = 100), row("c", score = 2.0))

        assertEquals(listOf("b", "c", "a"), sort(rows, LibrarySortKey.TrackerScore).ids())
        assertEquals(listOf("c", "b", "a"), sort(rows, LibrarySortKey.LatestUpdated).ids())
    }

    @Test
    fun `reading progress sinks unknown totals in both directions`() {
        val rows =
            listOf(
                row("none"),
                row("zero", known = 0),
                row("low", known = 10, read = 1),
                row("high", known = 10, read = 8),
            )

        assertEquals(listOf("low", "high", "none", "zero"), sort(rows, LibrarySortKey.ReadingProgress).ids())
        assertEquals(listOf("high", "low", "none", "zero"), sort(rows, LibrarySortKey.ReadingProgress, descending = true).ids())
    }

    @Test
    fun `random is deterministic for one seed whatever the input order`() {
        val rows = (0 until 20).map { row("$it") }

        val one = sort(rows, LibrarySortKey.Random)
        val two = sort(rows.reversed(), LibrarySortKey.Random)

        assertEquals(one.ids(), two.ids())
        assertFalse(one.ids() == rows.ids())
    }

    @Test
    fun `custom order lists placed titles first and unplaced titles last by title`() {
        val rows = listOf(row("a", title = "Zed"), row("b", title = "Beta"), row("c", title = "Alpha"), row("d", title = "Delta"))
        val placed = mapOf("src:d" to 0, "src:gone" to 1, "src:a" to 2)

        val sorted = LibraryOrdering.sort(rows, LibraryOrder.Custom(descending = false), placed)

        assertEquals(listOf("d", "a", "c", "b"), sorted.ids())
    }

    @Test
    fun `custom order keeps pinned first and unplaced titles last when reversed`() {
        val rows = listOf(row("a"), row("b"), row("c", pinned = true), row("d"))
        val placed = mapOf("src:a" to 0, "src:b" to 1)

        val sorted = LibraryOrdering.sort(rows, LibraryOrder.Custom(descending = true), placed)

        assertEquals(listOf("c", "b", "a", "d"), sorted.ids())
    }

    @Test
    fun `the progress chips mirror the rules`() {
        val started = row("started", known = 10, read = 3)
        val done = row("done", known = 10, read = 10)
        val blind = row("blind", read = 2)
        val fresh = row("fresh")
        val downloaded = setOf("src:done")
        val tracked = setOf("src:done")

        fun matches(
            chip: LibraryProgressFilter,
            row: LibraryRow,
        ) = LibraryOrdering.matches(chip, row, downloaded, tracked)

        assertTrue(matches(LibraryProgressFilter.Started, started))
        assertFalse(matches(LibraryProgressFilter.Started, done))
        assertTrue(matches(LibraryProgressFilter.Completed, done))
        assertTrue(matches(LibraryProgressFilter.Unread, fresh))
        assertFalse(matches(LibraryProgressFilter.Unread, blind))
        assertTrue(matches(LibraryProgressFilter.Started, blind))
        assertFalse(matches(LibraryProgressFilter.Completed, blind))
        assertTrue(matches(LibraryProgressFilter.Downloaded, done))
        assertFalse(matches(LibraryProgressFilter.Downloaded, started))
        assertTrue(matches(LibraryProgressFilter.Tracked, done))
        assertTrue(matches(LibraryProgressFilter.All, fresh))
    }

    @Test
    fun `a facet matches any of its picks and facets combine`() {
        val ongoing = row("a", source = "x", status = "Ongoing")
        val finished = row("b", source = "y", status = "Completed")
        val rows = listOf(ongoing, finished)

        val bySource = LibraryFilters(sourceIds = setOf("x"))
        val byStatus = LibraryFilters(statuses = setOf(MangaStatus.Completed))
        val both = LibraryFilters(sourceIds = setOf("x"), statuses = setOf(MangaStatus.Completed))

        assertEquals(listOf("a"), rows.filter { LibraryOrdering.matches(bySource, it) }.ids())
        assertEquals(listOf("b"), rows.filter { LibraryOrdering.matches(byStatus, it) }.ids())
        assertEquals(emptyList(), rows.filter { LibraryOrdering.matches(both, it) }.ids())
        assertEquals(2, rows.count { LibraryOrdering.matches(LibraryFilters(), it) })
    }

    @Test
    fun `the bookmarked facet keeps the titles the preferences name and counts as one facet`() {
        val starred = row("a")
        val plain = row("b")
        val only = LibraryFilters(bookmarkedOnly = true)
        val rows = listOf(starred, plain)

        assertEquals(listOf("a"), rows.filter { LibraryOrdering.matches(only, it, setOf(starred.key)) }.ids())
        assertEquals(emptyList(), rows.filter { LibraryOrdering.matches(only, it) }.ids())
        assertEquals(2, rows.count { LibraryOrdering.matches(LibraryFilters(), it) })
        assertEquals(1, only.activeCount)
        assertEquals(2, only.copy(sourceIds = setOf("x")).activeCount)
        assertEquals(LibraryFilters(), only.clearedFacets())
    }

    @Test
    fun `the type filter reads a source with no medium as comics and a both source as either`() {
        val unknown = row("u", medium = null)
        val comic = row("c", medium = SourceMedium.Comics)
        val novel = row("n", medium = SourceMedium.Novel)
        val both = row("b", medium = SourceMedium.Both)
        val rows = listOf(unknown, comic, novel, both)

        val comics = rows.filter { LibraryOrdering.contentTypeMatches(LibraryContentType.Comics, it) }
        val novels = rows.filter { LibraryOrdering.contentTypeMatches(LibraryContentType.Novels, it) }

        assertEquals(listOf("u", "c", "b"), comics.ids())
        assertEquals(listOf("n", "b"), novels.ids())
    }

    @Test
    fun `active count and clearing keep the persisted type`() {
        val filters =
            LibraryFilters(
                sourceIds = setOf("x"),
                statuses = setOf(MangaStatus.Ongoing),
                contentType = LibraryContentType.Novels,
            )

        assertEquals(3, filters.activeCount)
        assertEquals(LibraryFilters(contentType = LibraryContentType.Novels), filters.clearedFacets())
        assertTrue(LibraryFilters().isEmpty)
    }

    @Test
    fun `search matches the title ignoring case and a blank search matches everything`() {
        val title = row("a", title = "Solo Leveling")

        assertTrue(LibraryOrdering.matchesSearch(title, "  LEVEL "))
        assertFalse(LibraryOrdering.matchesSearch(title, "tower"))
        assertTrue(LibraryOrdering.matchesSearch(title, "   "))
    }

    @Test
    fun `the continue rail is the most recently read first and leaves out finished and never started titles`() {
        val recent = row("recent", known = 10, read = 2, lastRead = 900)
        val older = row("older", known = 10, read = 1, lastRead = 100)
        val onlyMarks = row("marks", known = 10, read = 4)
        val finished = row("done", known = 10, read = 10, lastRead = 950)
        val never = row("never", known = 10, pinned = true, newCount = 5)
        val unknownTotal = row("blind", lastRead = 500)

        val rail = LibraryOrdering.continueReading(listOf(older, finished, never, onlyMarks, recent, unknownTotal))

        assertEquals(listOf("recent", "blind", "older", "marks"), rail.ids())
    }

    @Test
    fun `the continue rail holds at most twelve`() {
        val rows = (1..20).map { row("t$it", known = 5, read = 1, lastRead = it.toLong()) }

        assertEquals(12, LibraryOrdering.continueReading(rows).size)
        assertEquals(
            "t20",
            LibraryOrdering
                .continueReading(rows)
                .first()
                .series.mangaId,
        )
    }

    @Test
    fun `the rail resolves a category sort against the library sort`() {
        val libraryDefault = LibrarySort(LibrarySortKey.LastRead, descending = true)
        val plain = category(CategorySortMode.LibraryDefault)
        val titled = category(CategorySortMode.Title, descending = true)
        val custom = category(CategorySortMode.CustomOrder, descending = true)
        val random = category(CategorySortMode.Random)

        assertEquals(LibraryOrder.By(LibrarySortKey.LastRead, true), LibraryOrder.resolve(libraryDefault, null))
        assertEquals(LibraryOrder.By(LibrarySortKey.LastRead, true), LibraryOrder.resolve(libraryDefault, plain))
        assertEquals(LibraryOrder.By(LibrarySortKey.Title, true), LibraryOrder.resolve(libraryDefault, titled))
        assertEquals(LibraryOrder.Custom(true), LibraryOrder.resolve(libraryDefault, custom))
        assertEquals(LibraryOrder.Shuffled(3L), LibraryOrder.resolve(libraryDefault, random, seed = 3L))
    }

    @Test
    fun `an unknown stored sort mode reads as the library default`() {
        assertEquals(CategorySortMode.LibraryDefault, CategorySortMode.fromStored("somethingNew"))
        assertEquals(CategorySortMode.LibraryDefault, CategorySortMode.fromStored(null))
        assertEquals(CategorySortMode.ReadingProgress, CategorySortMode.fromStored("readingProgress"))
    }

    private fun category(
        mode: CategorySortMode,
        descending: Boolean = false,
    ) = Category(id = "c", name = "C", sortOrder = 0, updatedAtEpochMillis = 0L, sortMode = mode, sortDescending = descending)
}
