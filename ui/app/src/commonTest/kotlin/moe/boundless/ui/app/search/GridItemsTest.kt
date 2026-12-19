package moe.boundless.ui.app.search

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.MangaStatus
import moe.boundless.feature.search.SearchSection
import moe.boundless.feature.search.SourceSearchStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GridItemsTest {
    @Test
    fun `a header is keyed h and the source id with the header content type`() {
        val items = GridItems.of(listOf(section("alpha", "m1")), emptyList())
        val header = items.first()
        assertIs<SearchGridItem.Header>(header)
        assertEquals("h:alpha", header.key)
        assertEquals("header", header.contentType)
    }

    @Test
    fun `a card is keyed c with the source id and the manga id with the card content type`() {
        val items = GridItems.of(listOf(section("alpha", "m1")), emptyList())
        val card = items[1]
        assertIs<SearchGridItem.Card>(card)
        assertEquals("c:alpha:m1", card.key)
        assertEquals("card", card.contentType)
    }

    @Test
    fun `a header spans the grid and a card takes one cell`() {
        val items = GridItems.of(listOf(section("alpha", "m1")), emptyList())
        assertTrue(items[0].fullWidth)
        assertTrue(!items[1].fullWidth)
    }

    @Test
    fun `each source lists its header and then its cards in source order`() {
        val items = GridItems.of(listOf(section("a", "m1", "m2"), section("b", "m3")), emptyList())
        assertEquals(listOf("h:a", "c:a:m1", "c:a:m2", "h:b", "c:b:m3"), items.map { it.key })
    }

    @Test
    fun `the same title in two sources has two different keys`() {
        val items = GridItems.of(listOf(section("a", "m1"), section("b", "m1")), emptyList())
        val keys = items.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `a repeated card id is listed once`() {
        val repeated = section("a", "m1", "m1", "m2")
        val keys = GridItems.of(listOf(repeated), emptyList()).map { it.key }
        assertEquals(listOf("h:a", "c:a:m1", "c:a:m2"), keys)
    }

    @Test
    fun `a repeated source is listed once`() {
        val keys = GridItems.of(listOf(section("a", "m1"), section("a", "m1")), emptyList()).map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `suggestions come first as one full width cell`() {
        val items = GridItems.of(listOf(section("a", "m1")), listOf(suggestion(), suggestion(mangaId = "s2")))
        val first = items.first()
        assertIs<SearchGridItem.Suggestions>(first)
        assertEquals(2, first.items.size)
        assertEquals("suggestions", first.contentType)
        assertTrue(first.fullWidth)
        assertEquals(1, items.count { it is SearchGridItem.Suggestions })
    }

    @Test
    fun `no suggestions means no suggestions cell`() {
        assertTrue(GridItems.of(listOf(section("a", "m1")), emptyList()).none { it is SearchGridItem.Suggestions })
    }

    @Test
    fun `the suggestions key never equals a header or card key`() {
        val keys = GridItems.of(listOf(section("suggestions", "suggestions")), listOf(suggestion())).map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `a header counts the results of its source`() {
        val header = GridItems.of(listOf(section("a", "m1", "m2")), emptyList()).first() as SearchGridItem.Header
        assertEquals(LabelRules.resultCount(2), header.count)
    }

    @Test
    fun `a source with no results is a header alone saying no results`() {
        val items = GridItems.of(listOf(section("a")), emptyList())
        assertEquals(1, items.size)
        assertEquals(LabelRules.resultCount(0), (items[0] as SearchGridItem.Header).count)
    }

    @Test
    fun `the header icon is the source icon scoped to the source`() {
        val header = GridItems.of(listOf(section("a", "m1", iconUrl = "https://example.com/a.png")), emptyList()).first()
        assertEquals(ImageRef(url = "https://example.com/a.png", sourceId = "a"), (header as SearchGridItem.Header).icon)
    }

    @Test
    fun `a blank or missing icon address is no icon`() {
        val blank = GridItems.of(listOf(section("a", "m1", iconUrl = "  ")), emptyList()).first() as SearchGridItem.Header
        val missing = GridItems.of(listOf(section("b", "m1", iconUrl = null)), emptyList()).first() as SearchGridItem.Header
        assertNull(blank.icon)
        assertNull(missing.icon)
    }

    @Test
    fun `a card carries its length line`() {
        val cards = listOf(resultCard("m1", chapters = 1), resultCard("m2", chapters = null))
        val source = SearchSection("a", "Alpha", null, SourceSearchStatus.Done, cards)
        val items = GridItems.of(listOf(source), emptyList())
        assertEquals(LabelRules.length(1, MangaStatus.Ongoing), (items[1] as SearchGridItem.Card).length)
        assertNull((items[2] as SearchGridItem.Card).length)
    }

    @Test
    fun `the place of the header of a source is found by its id`() {
        val items = GridItems.of(listOf(section("a", "m1", "m2"), section("b", "m3")), listOf(suggestion()))
        assertEquals(1, GridItems.headerIndex(items, "a"))
        assertEquals(4, GridItems.headerIndex(items, "b"))
        assertEquals(-1, GridItems.headerIndex(items, "c"))
    }

    @Test
    fun `nothing in gives nothing out`() {
        assertTrue(GridItems.of(emptyList(), emptyList()).isEmpty())
    }
}
