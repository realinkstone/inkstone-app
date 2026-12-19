package moe.boundless.core.model.reader.novel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The quote and name rules of a shared card: the quote group of `novel_excerpt_card_test` and the size ladder. */
class ExcerptCardTest {
    @Test
    fun `a quote has no indent characters or runs of whitespace`() {
        assertEquals("She said nothing.\nHe left.", ExcerptCard.quote(listOf("  She said   nothing.", "　　He  left.\n")))
    }

    @Test
    fun `a quote drops empty lines`() {
        assertEquals("one\ntwo", ExcerptCard.quote(listOf("  ", "one", " ", "two")))
    }

    @Test
    fun `a quote past the limit is cut with an ellipsis`() {
        val cut = ExcerptCard.quote(listOf(List(600) { "word" }.joinToString(" ")))

        assertTrue(cut.length <= ExcerptCard.MAX_CHARS + 1)
        assertTrue(cut.endsWith("…"))
        assertEquals("short", ExcerptCard.quote(listOf("short")))
    }

    @Test
    fun `a cut goes back to a word when that keeps most of the limit`() {
        val cut = ExcerptCard.quote(listOf(List(300) { "wordy" }.joinToString(" ")))

        assertTrue(cut.dropLast(1).endsWith("wordy"))
        assertFalse(cut.dropLast(1).endsWith(" "))
    }

    @Test
    fun `a cut with no space near the limit takes the whole limit`() {
        val cut = ExcerptCard.quote(listOf("x".repeat(2000)))

        assertEquals(ExcerptCard.MAX_CHARS + 1, cut.length)
    }

    @Test
    fun `a cut never ends on half a surrogate pair`() {
        val emoji = "😀"
        val cut = ExcerptCard.quote(listOf("x".repeat(ExcerptCard.MAX_CHARS - 1) + emoji + "tail"))

        assertEquals("x".repeat(ExcerptCard.MAX_CHARS - 1) + "…", cut)
    }

    @Test
    fun `a blank reader name falls back to the default label`() {
        assertEquals(ExcerptCard.DEFAULT_READER_NAME, ExcerptCard.readerName(""))
        assertEquals(ExcerptCard.DEFAULT_READER_NAME, ExcerptCard.readerName("    "))
        assertEquals("Mira", ExcerptCard.readerName("  Mira  "))
    }

    @Test
    fun `the quote shrinks as it grows`() {
        assertEquals(21.0, ExcerptCard.quoteSize(1))
        assertEquals(21.0, ExcerptCard.quoteSize(120))
        assertEquals(18.0, ExcerptCard.quoteSize(121))
        assertEquals(18.0, ExcerptCard.quoteSize(400))
        assertEquals(16.0, ExcerptCard.quoteSize(401))
        assertEquals(16.0, ExcerptCard.quoteSize(800))
        assertEquals(14.5, ExcerptCard.quoteSize(801))
        assertEquals(14.5, ExcerptCard.quoteSize(ExcerptCard.MAX_CHARS))
    }

    @Test
    fun `the templates keep the order the Flutter app stored`() {
        assertEquals(listOf("Plain", "Margin", "Folio"), ExcerptTemplate.entries.map { it.name })
    }
}
