package moe.boundless.ui.app.browse

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TitleFactsTest {
    @Test
    fun `a synopsis loses its markup and its runs of spaces`() {
        assertEquals("A girl & her dragon.", TitleFacts.clean("<p>A girl &amp; her\n  dragon.</p>"))
        assertNull(TitleFacts.clean("<br/>  "))
        assertNull(TitleFacts.clean(null))
    }

    @Test
    fun `the hero shows the first three tags`() {
        val facts = TitleFacts(listOf(" Animation ", "", "Fantasy", "Adventure", "Drama"), null)
        assertEquals(listOf("Animation", "Fantasy", "Adventure"), facts.shownTags)
    }

    @Test
    fun `the line under a hero title is the tags or else the first genre of the card`() {
        val card = titleCard().copy(genres = listOf("Animation"))
        assertEquals("Animation", heroFacts(card, facts = null))
        assertEquals("Fantasy · Drama", heroFacts(card, TitleFacts(listOf("Fantasy", "Drama"), "A story.")))
        assertEquals("", heroFacts(card.copy(genres = emptyList()), TitleFacts(emptyList(), null)))
    }
}
