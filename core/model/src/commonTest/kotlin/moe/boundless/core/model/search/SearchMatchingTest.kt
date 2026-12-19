package moe.boundless.core.model.search

import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.library.row
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** The `matchesSearchQuery` cases of the Flutter `search_screen_test` and `search_screen_options_test`. */
class SearchMatchingTest {
    private fun manga(
        title: String,
        author: String? = null,
        tags: List<String> = emptyList(),
    ) = SourceManga(
        mangaId = title,
        title = title,
        image = null,
        headers = null,
        summary = null,
        tags = tags,
        chapterCount = null,
        completed = false,
        publisher = null,
        status = null,
        contentRating = null,
        medium = null,
        author = author,
        communityRating = null,
        volumesId = null,
    )

    @Test
    fun `a result matching neither title nor author is dropped`() {
        val theMatch = manga("Ode of the Brave", author = "REDICE Studio")
        val results = listOf(manga("A Regressor's Tale of Cultivation", author = "Tremendous"), manga("The Ruler Of Darkness"), theMatch)

        val out = SearchMatching.matches(results, "ode")

        assertEquals(1, out.size)
        assertSame(theMatch, out.single())
    }

    @Test
    fun `matching ignores case and works on a partial title`() {
        val ode = manga("Ode of the Brave")

        assertEquals(listOf(ode), SearchMatching.matches(listOf(ode), "ODE"))
        assertEquals(listOf(ode), SearchMatching.matches(listOf(ode), "Ode of the Brave"))
    }

    @Test
    fun `title matches sort before author only matches`() {
        val byAuthor = manga("Star Chaser", author = "Odell Grant")
        val byTitle = manga("An Ode to Iron", author = "Someone Else")

        assertEquals(listOf(byTitle, byAuthor), SearchMatching.matches(listOf(byAuthor, byTitle), "ode"))
    }

    @Test
    fun `an empty or blank query passes every result through unchanged`() {
        val results = listOf(manga("A"), manga("B"))

        assertEquals(results, SearchMatching.matches(results, ""))
        assertEquals(results, SearchMatching.matches(results, "   "))
    }

    @Test
    fun `a result with no author never throws on the author check`() {
        assertEquals(1, SearchMatching.matches(listOf(manga("Ode of the Brave")), "ode").size)
    }

    private val byTitle = manga("Dragon Quest", tags = listOf("Fantasy"))
    private val byAuthor = manga("Other Tale", author = "Dragon Smith")
    private val byBoth = manga("Dragon Slayer", author = "Someone", tags = listOf("Dragon"))
    private val noMatch = manga("Unrelated", tags = listOf("Dragon"))
    private val all = listOf(byTitle, byAuthor, byBoth, noMatch)

    @Test
    fun `Everything is the title then author rule and tags change nothing`() {
        assertEquals(listOf(byTitle, byBoth, byAuthor), SearchMatching.matches(all, "dragon"))
    }

    @Test
    fun `Title keeps title matches only`() {
        assertEquals(listOf(byTitle, byBoth), SearchMatching.matches(all, "dragon", SearchMatchScope.Title))
    }

    @Test
    fun `Author keeps author matches only`() {
        assertEquals(listOf(byAuthor), SearchMatching.matches(all, "dragon", SearchMatchScope.Author))
    }

    @Test
    fun `Tag moves tag matches first but never keeps a tag only result`() {
        val out = SearchMatching.matches(all, "dragon", SearchMatchScope.Tag)

        assertEquals(listOf(byBoth, byTitle, byAuthor), out)
        assertEquals(false, noMatch in out)
    }

    @Test
    fun `Tag with no tags anywhere behaves like Everything`() {
        val plain = listOf(byTitle.copy(tags = emptyList()), byAuthor)

        assertEquals(SearchMatching.matches(plain, "dragon"), SearchMatching.matches(plain, "dragon", SearchMatchScope.Tag))
    }

    @Test
    fun `a blank query passes everything through in every scope`() {
        for (scope in SearchMatchScope.entries) {
            assertEquals(all, SearchMatching.matches(all, "  ", scope))
        }
    }

    @Test
    fun `suggestions list saved titles that contain the text with those that start with it first`() {
        val rows =
            listOf(
                row("1", title = "The Solo Path"),
                row("2", title = "Solo Leveling"),
                row("3", title = "Unrelated"),
                row("4", title = "A Solo Act"),
            )

        assertEquals(listOf("Solo Leveling", "A Solo Act", "The Solo Path"), SearchMatching.suggestions(rows, "solo").map { it.title })
    }

    @Test
    fun `suggestions stop at five`() {
        val rows = List(7) { row("$it", title = "Solo Leveling $it") }

        assertEquals(5, SearchMatching.suggestions(rows, "solo").size)
        assertEquals(2, SearchMatching.suggestions(rows, "solo", limit = 2).size)
    }

    @Test
    fun `suggestions match ignoring case and trim the text`() {
        val rows = listOf(row("1", title = "Solo Leveling"))

        assertEquals(1, SearchMatching.suggestions(rows, "  SOLO ").size)
    }

    @Test
    fun `no match or blank text suggests nothing`() {
        val rows = listOf(row("1", title = "Solo Leveling"))

        assertEquals(emptyList(), SearchMatching.suggestions(rows, "zzz"))
        assertEquals(emptyList(), SearchMatching.suggestions(rows, "  "))
        assertEquals(emptyList(), SearchMatching.suggestions(rows, "solo", limit = 0))
    }
}
