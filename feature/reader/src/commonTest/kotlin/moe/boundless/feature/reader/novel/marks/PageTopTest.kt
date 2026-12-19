package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.feature.reader.ReaderProgress
import kotlin.test.Test
import kotlin.test.assertEquals

/** The place a share of the characters stands for, which is where a bookmark and a landing are put. */
class PageTopTest {
    private val paragraphs =
        listOf(
            "The rain had not stopped for three days.",
            "She said nothing, and he said nothing.",
            "He went out to the barn.",
            "x",
            "Last lines of the chapter, with a few more words in them.",
        )

    @Test
    fun `every place in the text comes back from its own share`() {
        val document = ProseDocument(paragraphs)
        for ((p, text) in paragraphs.withIndex()) {
            for (offset in text.indices) {
                val place = ProseAnchor(p, offset)

                val top = PageTop.of(paragraphs, ReaderProgress(fraction = document.fractionOf(place)))

                assertEquals(place, top, "paragraph $p offset $offset")
            }
        }
    }

    @Test
    fun `the start of the text is the start`() {
        assertEquals(ProseAnchor(0, 0), PageTop.of(paragraphs, ReaderProgress(fraction = 0.0)))
    }

    @Test
    fun `text that fits reads as the end and its top is the start`() {
        assertEquals(ProseAnchor(0, 0), PageTop.of(paragraphs, ReaderProgress(fraction = 1.0)))
    }

    @Test
    fun `no text has no place`() {
        assertEquals(ProseAnchor(0, 0), PageTop.of(emptyList(), ReaderProgress(fraction = 0.5)))
    }

    @Test
    fun `a share of the characters of a long chapter lands in the right paragraph`() {
        val long = List(200) { "Paragraph number $it of the long chapter, with some words." }
        val document = ProseDocument(long)
        for (p in listOf(0, 1, 50, 133, 199)) {
            val place = ProseAnchor(p, 10)

            assertEquals(place, PageTop.of(long, ReaderProgress(fraction = document.fractionOf(place))))
        }
    }

    @Test
    fun `a landing share brings the place back to the same character`() {
        val document = ProseDocument(paragraphs)
        for ((p, text) in paragraphs.withIndex()) {
            for (offset in text.indices) {
                val share = MarkLanding.fractionOf(paragraphs, p, offset)

                assertEquals(ProseAnchor(p, offset), document.anchorAt(share), "paragraph $p offset $offset")
            }
        }
    }

    @Test
    fun `a landing share of no text is the start`() {
        assertEquals(0.0, MarkLanding.fractionOf(emptyList(), 0, 0))
    }
}
