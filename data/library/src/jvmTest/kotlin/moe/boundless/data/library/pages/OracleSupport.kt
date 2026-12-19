package moe.boundless.data.library.pages

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryFilters
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryPage
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibraryScope
import moe.boundless.core.model.library.LibraryVisibility
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** One way the Library narrows its list: a chip, the facets of the Filters sheet and the search. */
internal class Narrowing(
    val name: String,
    val progress: LibraryProgressFilter = LibraryProgressFilter.All,
    val filters: LibraryFilters = LibraryFilters(),
    val search: String = "",
)

/** The cases the oracle runs every sort through. */
internal object Narrowings {
    val all: List<Narrowing> =
        listOf(
            Narrowing("nothing"),
            Narrowing("unread chip", progress = LibraryProgressFilter.Unread),
            Narrowing("started chip", progress = LibraryProgressFilter.Started),
            Narrowing("completed chip", progress = LibraryProgressFilter.Completed),
            Narrowing("one source", filters = LibraryFilters(sourceIds = setOf("alpha"))),
            Narrowing("two sources", filters = LibraryFilters(sourceIds = setOf("beta", "delta"))),
            Narrowing("a source with no titles", filters = LibraryFilters(sourceIds = setOf("nowhere"))),
            Narrowing("ongoing", filters = LibraryFilters(statuses = setOf(MangaStatus.Ongoing))),
            Narrowing("cancelled", filters = LibraryFilters(statuses = setOf(MangaStatus.Cancelled))),
            Narrowing("hiatus", filters = LibraryFilters(statuses = setOf(MangaStatus.Hiatus))),
            Narrowing("unknown status", filters = LibraryFilters(statuses = setOf(MangaStatus.Unknown))),
            Narrowing("ongoing or unknown", filters = LibraryFilters(statuses = setOf(MangaStatus.Ongoing, MangaStatus.Unknown))),
            Narrowing("completed or hiatus", filters = LibraryFilters(statuses = setOf(MangaStatus.Completed, MangaStatus.Hiatus))),
            Narrowing("comics", filters = LibraryFilters(contentType = LibraryContentType.Comics)),
            Narrowing("novels", filters = LibraryFilters(contentType = LibraryContentType.Novels)),
            Narrowing("search dragon", search = "dragon"),
            Narrowing("search one letter", search = "o"),
            Narrowing("search percent", search = "%"),
            Narrowing("search underscore", search = "_"),
            Narrowing("search backslash", search = "\\"),
            Narrowing("search a percent title", search = "100%"),
            Narrowing("search with spaces and capitals", search = "  SOLO "),
            Narrowing("search accented", search = "café"),
            Narrowing("search japanese", search = "東京"),
            Narrowing("search with no match", search = "zzz"),
            Narrowing(
                "every facet at once",
                progress = LibraryProgressFilter.Started,
                filters =
                    LibraryFilters(
                        sourceIds = setOf("beta", "delta"),
                        statuses = setOf(MangaStatus.Ongoing, MangaStatus.Completed, MangaStatus.Unknown),
                        contentType = LibraryContentType.Comics,
                    ),
                search = "a",
            ),
        )

    val scopes: List<LibraryScope> = listOf(LibraryScope.All, LibraryScope.Uncategorized, LibraryScope.Shelf(PagesFixture.BIG))
}

/** The query of [narrowing] in [scope] ordered by [order]. */
internal fun query(
    scope: LibraryScope,
    order: LibraryOrder,
    narrowing: Narrowing = Narrowing("nothing"),
): LibraryQuery = LibraryQuery(scope, order, narrowing.progress, narrowing.filters, narrowing.search)

/**
 * The pages a call by call walk must produce for [expected] by calls of [size]: the first leads with every pinned title and holds
 * [size] others, each later page holds [size], and the last may hold fewer. An empty answer is one empty page.
 */
internal fun expectedChunks(
    expected: List<LibraryRow>,
    size: Int,
): List<List<String>> {
    val pinned = expected.takeWhile { it.pinned }
    val rest = expected.drop(pinned.size).chunked(size)
    val first = pinned + (rest.firstOrNull() ?: emptyList())
    return listOf(first.map(LibraryRow::key)) + rest.drop(1).map { chunk -> chunk.map(LibraryRow::key) }
}

/** Asserts that [pages] are exactly the pages of [expected] by [size], row for row, and that the cursor chain was well formed. */
internal fun assertPagesEqual(
    expected: List<LibraryRow>,
    pages: List<LibraryPage>,
    size: Int,
    label: String,
) {
    assertEquals(expectedChunks(expected, size), pages.map { page -> page.rows.map(LibraryRow::key) }, label)
    assertEquals(expected, pages.flatMap { it.rows }, "$label: rows")
    pages.dropLast(1).forEachIndexed { index, page -> assertTrue(page.next != null, "$label: page $index ended early") }
    assertEquals(null, pages.last().next, "$label: last page")
    pages.drop(1).forEachIndexed { index, page ->
        assertTrue(page.rows.none { it.pinned }, "$label: page ${index + 1} holds a pinned title")
    }
}

/** A visibility rule that hides the rows [hides] answers true for. */
internal fun hiding(hides: (LibraryRow) -> Boolean): LibraryVisibility = LibraryVisibility { row -> !hides(row) }
