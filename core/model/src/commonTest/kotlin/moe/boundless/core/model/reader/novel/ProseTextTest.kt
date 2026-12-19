package moe.boundless.core.model.reader.novel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** `proseParagraphs`, `indentProseParagraphs`, `isProseHeading` and `normalizeProseQuote`, from their Dart tests. */
class ProseTextTest {
    @Test
    fun `a title the source repeats is kept once`() {
        assertEquals(listOf("Chapter 1", "It began."), ProseText.paragraphs("Chapter 1\n\nchapter 1\n\nIt began."))
    }

    @Test
    fun `hard wraps join and blanks drop and later repeats stay`() {
        val text = "One line\nwrapped here.\n\n   \n\nSecond.\n\nSecond.\n\n"

        assertEquals(listOf("One line wrapped here.", "Second.", "Second."), ProseText.paragraphs(text))
    }

    @Test
    fun `a windows line ending run splits a paragraph and single spaces survive`() {
        assertEquals(listOf("a b", "c  d"), ProseText.paragraphs("a b\r\n\r\nc  d"))
    }

    @Test
    fun `an empty text has no paragraphs`() {
        assertEquals(emptyList(), ProseText.paragraphs(""))
        assertEquals(emptyList(), ProseText.paragraphs(" \n \n "))
    }

    @Test
    fun `Latin paragraphs get two spaces and CJK paragraphs get two ideographic spaces`() {
        val out = ProseText.indentParagraphs(listOf("He walked home, slowly.", "\u4ED6\u8D70\u56DE\u5BB6\u3002"), chapterTitle = "")

        assertEquals("  He walked home, slowly.", out[0])
        assertEquals("\u3000\u3000\u4ED6\u8D70\u56DE\u5BB6\u3002", out[1])
    }

    @Test
    fun `a curly quote before CJK picks ideographic spaces and before Latin picks spaces`() {
        val out = ProseText.indentParagraphs(listOf("\u201C\u4F60\u597D\u3002\u201D", "\u201CHello there.\u201D"), chapterTitle = "")

        assertTrue(out[0].startsWith("\u3000\u3000"))
        assertTrue(out[1].startsWith("  \u201C"))
    }

    @Test
    fun `the chapter title is untouched case and spacing aside`() {
        val out = ProseText.indentParagraphs(listOf("  chapter   ONE ", "Text goes on and on here, fine."), chapterTitle = "Chapter One")

        assertEquals("  chapter   ONE ", out[0])
        assertTrue(out[1].startsWith("  Text"))
    }

    @Test
    fun `a short title line with no sentence ending and scene breaks are untouched`() {
        assertTrue(ProseText.isHeading("The Return"))
        assertTrue(ProseText.isHeading("* * *"))
        assertTrue(ProseText.isHeading("---"))
        assertTrue(ProseText.isHeading(""))
        assertFalse(ProseText.isHeading("The long road home was cold and grey and wet and we walked it all the same way"))
    }

    @Test
    fun `short dialogue with a sentence ending or an opening quote or dash is indented`() {
        assertFalse(ProseText.isHeading("Yes."))
        assertFalse(ProseText.isHeading("\u201CWait"))
        assertFalse(ProseText.isHeading("\u2014 and then"))
        assertFalse(ProseText.isHeading("\u300C\u3042\u3042\u300D"))
    }

    @Test
    fun `a paragraph is never indented twice and the length is kept`() {
        val once = ProseText.indentParagraphs(listOf("He walked home, slowly.", "Fin."), chapterTitle = "")
        val twice = ProseText.indentParagraphs(once, chapterTitle = "")

        assertEquals(once, twice)
        assertEquals(2, twice.size)
        assertEquals(emptyList(), ProseText.indentParagraphs(emptyList(), chapterTitle = "x"))
    }

    @Test
    fun `an empty chapter title never matches a body line`() {
        assertFalse(ProseText.isHeading("He said it twice, twice.", chapterTitle = ""))
    }

    @Test
    fun `a quote matches with the indent on or off`() {
        assertEquals("He walked home.", ProseText.normalizeQuote("  He   walked\nhome. "))
        assertEquals(ProseText.normalizeQuote("  He walked"), ProseText.normalizeQuote("He walked"))
    }
}
