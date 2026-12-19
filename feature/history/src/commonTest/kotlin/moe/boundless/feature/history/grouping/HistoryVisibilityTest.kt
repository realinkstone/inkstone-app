package moe.boundless.feature.history.grouping

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.library.HistoryLibraryScope
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.feature.history.HistoryFilters
import moe.boundless.feature.history.HistorySourcePill
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HistoryVisibilityTest {
    private val saved = rec("saved")
    private val loose = rec("loose")
    private val book = rec("book", source = "gutenberg", novel = true)
    private val downloaded = rec("dl", source = "asura")
    private val all = listOf(saved, loose, book, downloaded)

    private val lookups =
        HistoryLookups(
            inLibrary = { it.title == "saved" || it.title == "book" },
            downloaded = { it.title == "dl" },
            action = { if (it.title == "secret") ContentAction.Hide else ContentAction.Show },
        )

    private fun names(
        filters: HistoryFilters,
        source: List<HistoryRecord> = all,
        search: String = "",
    ): List<String> = visibleHistoryEntries(source, filters, lookups, search).map { it.title }

    @Test
    fun `no filters keeps everything that is not hidden`() {
        assertEquals(listOf("saved", "loose", "book", "dl"), names(HistoryFilters()))
        assertEquals(listOf("saved", "loose", "book", "dl"), names(HistoryFilters(), all + rec("secret")))
    }

    @Test
    fun `the library scope splits saved from the rest`() {
        assertEquals(listOf("saved", "book"), names(HistoryFilters(libraryScope = HistoryLibraryScope.InLibrary)))
        assertEquals(listOf("loose", "dl"), names(HistoryFilters(libraryScope = HistoryLibraryScope.NotInLibrary)))
    }

    @Test
    fun `comics and novels split by medium`() {
        assertEquals(listOf("book"), names(HistoryFilters(contentType = LibraryContentType.Novels)))
        assertEquals(listOf("saved", "loose", "dl"), names(HistoryFilters(contentType = LibraryContentType.Comics)))
    }

    @Test
    fun `downloaded keeps downloaded titles and a source pill narrows`() {
        assertEquals(listOf("dl"), names(HistoryFilters(downloadedOnly = true)))
        assertEquals(listOf("book"), names(HistoryFilters(sourceIds = setOf("gutenberg"))))
    }

    @Test
    fun `a source filter with two sources keeps either`() {
        assertEquals(listOf("book", "dl"), names(HistoryFilters(sourceIds = setOf("gutenberg", "asura"))))
    }

    @Test
    fun `facets combine`() {
        val combined =
            HistoryFilters(libraryScope = HistoryLibraryScope.NotInLibrary, downloadedOnly = true, sourceIds = setOf("asura"))
        assertEquals(listOf("dl"), names(combined))
        assertTrue(names(HistoryFilters(libraryScope = HistoryLibraryScope.InLibrary, downloadedOnly = true)).isEmpty())
    }

    @Test
    fun `hiding never changes the stored entries`() {
        val source = all + rec("secret")

        names(HistoryFilters(), source)

        assertEquals(5, source.size)
    }

    // The search

    @Test
    fun `the search matches the title ignoring case`() {
        assertEquals(listOf("loose"), names(HistoryFilters(), search = "LOO"))
    }

    @Test
    fun `the search matches the chapter label ignoring case`() {
        val labelled = listOf(rec("one", label = "Chapter 12: The Bridge"), rec("two", label = "Chapter 3"))

        assertEquals(listOf("one"), names(HistoryFilters(), labelled, search = "the bridge"))
    }

    @Test
    fun `the search is trimmed and a blank one matches everything`() {
        assertEquals(listOf("loose"), names(HistoryFilters(), search = "  loose  "))
        assertEquals(4, names(HistoryFilters(), search = "   ").size)
    }

    @Test
    fun `the search combines with the facets`() {
        assertEquals(emptyList(), names(HistoryFilters(libraryScope = HistoryLibraryScope.InLibrary), search = "loose"))
        assertEquals(listOf("saved"), names(HistoryFilters(libraryScope = HistoryLibraryScope.InLibrary), search = "sav"))
    }

    @Test
    fun `the search finds a title by an older chapter and keeps the record that matched`() {
        val furthest = rec("Solo", hoursAgo(1), number = 20.0, label = "Chapter 20")
        val older = rec("Solo", hoursAgo(9), number = 2.0, label = "Chapter 2: Start")

        val found = visibleHistoryEntries(listOf(furthest, older), HistoryFilters(), lookups, "start")

        assertEquals(listOf(older), found)
    }

    // The pills and the counts

    @Test
    fun `source options count titles and most titles come first`() {
        val options = historySourceOptions(listOf(rec("a"), rec("a", chapter = "c2"), rec("b"), rec("c", source = "asura")))

        assertEquals(listOf("toonily", "asura"), options.map { it.sourceId })
        assertEquals(listOf(2, 1), options.map { it.titleCount })
    }

    @Test
    fun `source options with the same count are ordered by name`() {
        val options =
            historySourceOptions(
                listOf(
                    rec("a", source = "z", sourceLabel = "Zeta"),
                    rec("b", source = "y", sourceLabel = "alpha"),
                    rec("c", source = "x", sourceLabel = "Beta"),
                ),
            )

        assertEquals(listOf("alpha", "Beta", "Zeta"), options.map { it.label })
    }

    @Test
    fun `a source option is labelled by the first record it sees and falls back to the id`() {
        val options =
            historySourceOptions(
                listOf(
                    rec("a", source = "asura", sourceLabel = "AsuraScans"),
                    rec("b", source = "asura", sourceLabel = "Asura Old"),
                    rec("c", source = "blank", sourceLabel = " "),
                ),
            )

        assertEquals(
            listOf(HistorySourcePill("asura", "AsuraScans", 2), HistorySourcePill("blank", "blank", 1)),
            options,
        )
    }

    @Test
    fun `two titles of one name from two sources count in two options`() {
        val options = historySourceOptions(listOf(rec("Solo", source = "a"), rec("Solo", source = "b")))

        assertEquals(listOf(1, 1), options.map { it.titleCount })
    }

    @Test
    fun `facet counts count a title once`() {
        val counts =
            historyFacetCounts(
                listOf(saved, saved, loose, book, downloaded),
                lookups,
            )

        assertEquals(2, counts.inLibrary)
        assertEquals(2, counts.notInLibrary)
        assertEquals(1, counts.downloaded)
        assertEquals(3, counts.comics)
        assertEquals(1, counts.novels)
    }
}
